#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""番茄专注 (FocusTomato) 内置提示音生成器。

用途
----
以「纯标准库」(wave / struct / math / random / array) 合成 4 个内置提示音，
输出到 app/src/main/res/raw/ 下，并在生成后立即做自检。脚本是幂等的：
重复执行会覆盖同名 WAV，内容由固定随机种子保证可复现。

规格（由项目契约固定，勿随意调整）
--------------------------------
* WAV / RIFF，PCM 16-bit signed little-endian
* 44100 Hz，单声道（mono）
* 时长 0.4s - 1.6s，峰值约 -3 dBFS（振幅 0.70），首尾淡入淡出防爆音
* 单文件 < 200 KB
* 文件名：bell.wav / chime.wav / wood.wav / digital.wav
  （与 domain/model/Models.kt 中 AppSettings.SOUND_IDS 一一对应）

用法
----
    python tools/gen_sounds.py              # 生成到默认 res/raw 目录并自检
    python tools/gen_sounds.py --out DIR    # 生成到指定目录
    python tools/gen_sounds.py --verify-only  # 只自检现有文件

设计说明
--------
bell    钟声：1046.5Hz(C6) 基频 + 2.0/2.98/4.2/5.43 非谐泛音，指数衰减，附加
        8ms 高频起振噪声（strike），听感清脆、余音悠长。
chime   风铃：C5-E5-G5 三音上行，每音为小型钟体音色（基频 + 泛音），音头错开
        160ms，余音交叠成和弦感的叮咚。
wood    木质敲击：两声短促敲击（190/320Hz 阻尼正弦 + 2.6kHz 高频瞬态 + 短噪声），
        快速衰减，第二声稍轻，模拟木质节拍器/木鱼。
digital 电子音：两声短促提示音（D6 方波近似音 + E6 正弦音），带 3ms 淡入淡出，
        干净利落不刺耳。
"""

from __future__ import annotations

import argparse
import array
import math
import random
import struct
import sys
import wave
from pathlib import Path

SAMPLE_RATE = 44_100
CHANNELS = 1
SAMPLE_WIDTH = 2  # bytes, 16-bit PCM
PEAK = 0.70  # ≈ -3.1 dBFS，留足余量避免削波
MAX_PEAK = 0.95  # 自检阈值
MIN_DURATION = 0.4
MAX_DURATION = 1.6
MAX_BYTES = 200 * 1024
TWO_PI = 2.0 * math.pi

SOUND_FILES = ("bell", "chime", "wood", "digital")


# --------------------------------------------------------------------------- #
# 基础工具
# --------------------------------------------------------------------------- #
def db_to_amp(db: float) -> float:
    """分贝转线性振幅（-3dB -> 0.708）。保留此函数用于调整响度。"""
    return 10.0 ** (db / 20.0)


def seconds_to_samples(seconds: float) -> int:
    return int(round(seconds * SAMPLE_RATE))


def envelope_adsr(
    n: int,
    attack: float,
    decay: float,
    sustain: float = 0.0,
    release: float = 0.0,
    curve: float = 1.0,
) -> list[float]:
    """采样级 ADSR 包络；decay 指数回落。返回长度 n 的 0..1 列表。"""
    a = max(1, seconds_to_samples(attack)) if attack > 0 else 1
    d = max(1, seconds_to_samples(decay)) if decay > 0 else 1
    r = max(1, seconds_to_samples(release)) if release > 0 else 1
    out = [0.0] * n
    for i in range(n):
        if i < a:
            v = i / a
        elif i < a + d:
            v = 1.0 - (1.0 - sustain) * (1.0 - math.exp(-(i - a) / (d / 4.0)))
        else:
            v = sustain
        out[i] = v**curve
    if release > 0:
        for i in range(n):
            tail = n - 1 - i
            if tail < r:
                out[i] *= tail / r
    return out


def fade_edges(samples: list[float], fade_in: float, fade_out: float) -> None:
    """线性首尾淡入淡出（in-place），消除起止爆音。"""
    n = len(samples)
    fi = min(n, max(1, seconds_to_samples(fade_in)))
    fo = min(n, max(1, seconds_to_samples(fade_out)))
    for i in range(fi):
        samples[i] *= i / fi
    for i in range(fo):
        samples[n - 1 - i] *= i / fo


def add_partial(
    buf: list[float],
    freq: float,
    amp: float,
    decay_tau: float,
    start: float = 0.0,
    attack: float = 0.002,
    phase: float = 0.0,
) -> None:
    """向 buf 叠加一条指数衰减正/余弦分音。

    decay_tau : 振幅衰减到 1/e 所需秒数（越大余音越长）
    start     : 分音起始时间（秒）
    """
    offset = seconds_to_samples(start)
    if offset >= len(buf) or amp <= 0.0:
        return
    tau = max(1e-4, decay_tau)
    a = max(1, seconds_to_samples(attack))
    for i in range(offset, len(buf)):
        t = (i - offset) / SAMPLE_RATE
        env = math.exp(-t / tau)
        if i - offset < a:
            env *= (i - offset) / a
        buf[i] += amp * env * math.sin(TWO_PI * freq * t + phase)


def noise_burst(
    buf: list[float],
    amp: float,
    tau: float,
    start: float = 0.0,
    rng: random.Random | None = None,
    lowpass: float = 0.35,
) -> None:
    """短噪声瞬态（一阶低通，模拟敲击/起振的气声颗粒）。"""
    rng = rng or random.Random(7)
    offset = seconds_to_samples(start)
    prev = 0.0
    for i in range(offset, len(buf)):
        t = (i - offset) / SAMPLE_RATE
        env = math.exp(-t / max(1e-5, tau))
        if env < 1e-4:
            break
        x = rng.uniform(-1.0, 1.0)
        prev = prev + lowpass * (x - prev)
        buf[i] += amp * env * prev


def normalize(samples: list[float], peak: float = PEAK) -> list[float]:
    """缩放峰值到 target（先去掉 DC 偏置）。"""
    n = len(samples)
    if n == 0:
        return samples
    mean = sum(samples) / n
    out = [s - mean for s in samples]
    mx = max(abs(s) for s in out)
    if mx <= 1e-9:
        return [0.0] * n
    gain = peak / mx
    return [s * gain for s in out]


def to_pcm16(samples: list[float]) -> bytes:
    """浮点采样 -> 16bit little-endian PCM（四舍五入 + 硬限幅）。"""
    frames = array.array("h")
    for s in samples:
        v = int(round(s * 32767.0))
        if v > 32767:
            v = 32767
        elif v < -32768:
            v = -32768
        frames.append(v)
    return frames.tobytes()


def write_wav(path: Path, samples: list[float]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    pcm = to_pcm16(samples)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(CHANNELS)
        wf.setsampwidth(SAMPLE_WIDTH)
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(pcm)


# --------------------------------------------------------------------------- #
# 4 种音色
# --------------------------------------------------------------------------- #
def synth_bell(duration: float = 1.5) -> list[float]:
    """钟声：C6 基频 + 非谐泛音，指数衰减，带极短起振噪声。"""
    n = seconds_to_samples(duration)
    buf = [0.0] * n
    f0 = 1046.5  # C6
    # (频率倍数, 相对音量, 衰减时间常数秒) —— 泛音越高衰减越快，模拟金属钟体
    partials = (
        (1.000, 1.00, 0.52),
        (2.000, 0.42, 0.34),
        (2.980, 0.26, 0.22),
        (4.200, 0.17, 0.15),
        (5.430, 0.10, 0.10),
        (8.060, 0.05, 0.06),
    )
    for ratio, amp, tau in partials:
        add_partial(buf, f0 * ratio, amp, tau, attack=0.0015)
    # 轻微失谐高音，产生"亮"的拍频
    add_partial(buf, f0 * 2.005, 0.12, 0.20, attack=0.002)
    noise_burst(buf, amp=0.085, tau=0.0035, rng=random.Random(11), lowpass=0.55)
    fade_edges(buf, fade_in=0.002, fade_out=0.09)
    return normalize(buf)


def synth_chime(duration: float = 1.5) -> list[float]:
    """风铃：C5-E5-G5 三音上行，音头错开，余音交叠。"""
    n = seconds_to_samples(duration)
    buf = [0.0] * n
    notes = ((523.25, 0.00), (659.26, 0.16), (783.99, 0.32))
    for f0, start in notes:
        for ratio, amp, tau in (
            (1.000, 1.00, 0.42),
            (2.010, 0.34, 0.26),
            (3.030, 0.16, 0.16),
            (4.170, 0.08, 0.10),
        ):
            add_partial(buf, f0 * ratio, amp, tau, start=start, attack=0.003)
        noise_burst(buf, amp=0.05, tau=0.0025, start=start, rng=random.Random(23), lowpass=0.6)
    fade_edges(buf, fade_in=0.002, fade_out=0.10)
    return normalize(buf)


def synth_wood(duration: float = 0.55) -> list[float]:
    """木质敲击：两声短促敲击（低频本体 + 高频瞬态 + 气声颗粒）。"""
    n = seconds_to_samples(duration)
    buf = [0.0] * n
    hits = ((0.000, 1.00, 190.0), (0.170, 0.55, 214.0))
    for start, gain, body_freq in hits:
        add_partial(buf, body_freq, 0.90 * gain, 0.045, start=start, attack=0.0008)
        add_partial(buf, body_freq * 1.68, 0.40 * gain, 0.025, start=start, attack=0.0008)
        add_partial(buf, 2600.0, 0.18 * gain, 0.008, start=start, attack=0.0005)
        noise_burst(
            buf,
            amp=0.22 * gain,
            tau=0.0045,
            start=start,
            rng=random.Random(37 + int(start * 1000)),
            lowpass=0.75,
        )
    fade_edges(buf, fade_in=0.0008, fade_out=0.06)
    return normalize(buf)


def _soft_square(t: float, freq: float, harmonics: int = 3) -> float:
    """有限次谐波叠加的"软方波"（band-limited square）。

    只保留 1/3/5 次谐波：既有方波的电子味，又没有硬方波的高频毛刺；
    谐波数越多边沿越陡、相邻采样跳变越大，3 次是听感与爆音安全的最佳折中。
    """
    v = 0.0
    for k in range(1, harmonics + 1, 2):
        v += math.sin(TWO_PI * freq * k * t) / k
    return v * (4.0 / math.pi)


def synth_digital(duration: float = 0.5) -> list[float]:
    """电子音：两声短促提示音（软方波 + 正弦），干净利落。"""
    n = seconds_to_samples(duration)
    buf = [0.0] * n
    beeps = (
        # (起始秒, 时长秒, 频率, 波形, 音量)
        (0.000, 0.130, 1174.66, "square", 1.00),  # D6
        (0.190, 0.150, 1318.51, "sine", 0.85),  # E6
    )
    for start, length, freq, wave_kind, gain in beeps:
        offset = seconds_to_samples(start)
        length_n = seconds_to_samples(length)
        a = max(1, seconds_to_samples(0.004))
        r = max(1, seconds_to_samples(0.012))
        for j in range(length_n):
            if offset + j >= n:
                break
            t = j / SAMPLE_RATE
            env = 1.0
            if j < a:
                env = j / a
            tail = length_n - 1 - j
            if tail < r:
                env *= tail / r
            if wave_kind == "square":
                raw = _soft_square(t, freq)
            else:
                raw = math.sin(TWO_PI * freq * t)
            buf[offset + j] += gain * env * raw
    fade_edges(buf, fade_in=0.001, fade_out=0.05)
    return normalize(buf)


SYNTHS = {
    "bell": synth_bell,
    "chime": synth_chime,
    "wood": synth_wood,
    "digital": synth_digital,
}


# --------------------------------------------------------------------------- #
# 自检
# --------------------------------------------------------------------------- #
def verify_wav(path: Path) -> dict:
    """读取 WAV 并校验规格，返回自检数据字典。"""
    result: dict = {"file": path.name, "ok": True, "issues": []}

    def fail(msg: str) -> None:
        result["ok"] = False
        result["issues"].append(msg)

    if not path.is_file():
        fail("文件不存在")
        return result
    size = path.stat().st_size
    result["bytes"] = size
    if size >= MAX_BYTES:
        fail(f"文件过大 {size} >= {MAX_BYTES}")

    try:
        with wave.open(str(path), "rb") as wf:
            channels = wf.getnchannels()
            width = wf.getsampwidth()
            rate = wf.getframerate()
            frames = wf.getnframes()
            raw = wf.readframes(frames)
    except (wave.Error, EOFError, struct.error) as exc:  # noqa: BLE001
        fail(f"wave 无法读取: {exc}")
        return result

    duration = frames / float(rate) if rate else 0.0
    result.update(
        channels=channels,
        sample_width_bits=width * 8,
        sample_rate=rate,
        frames=frames,
        duration=round(duration, 4),
    )
    if channels != CHANNELS:
        fail(f"声道数 {channels} != {CHANNELS}")
    if width != SAMPLE_WIDTH:
        fail(f"位深 {width * 8}bit != 16bit")
    if rate != SAMPLE_RATE:
        fail(f"采样率 {rate} != {SAMPLE_RATE}")
    if not (MIN_DURATION <= duration <= MAX_DURATION):
        fail(f"时长 {duration:.3f}s 不在 {MIN_DURATION}-{MAX_DURATION}s")
    if len(raw) != frames * channels * width:
        fail("PCM 数据长度与帧数不一致")

    pcm = array.array("h")
    pcm.frombytes(raw[: frames * 2])
    if sys.byteorder == "big":  # WAV 为小端，大端机器上需翻转
        pcm.byteswap()
    if len(pcm) == 0:
        fail("无采样数据")
        return result

    peak = max(abs(v) for v in pcm) / 32768.0
    rms = math.sqrt(sum(float(v) * v for v in pcm) / len(pcm)) / 32768.0
    result["peak"] = round(peak, 4)
    result["peak_dbfs"] = round(20.0 * math.log10(peak), 2) if peak > 0 else -999.0
    result["rms"] = round(rms, 4)
    result["head_abs"] = round(abs(pcm[0]) / 32768.0, 5)
    result["tail_abs"] = round(abs(pcm[-1]) / 32768.0, 5)
    result["max_step"] = round(max(abs(pcm[i + 1] - pcm[i]) for i in range(len(pcm) - 1)) / 32768.0, 4)

    if peak > MAX_PEAK:
        fail(f"峰值 {peak:.3f} 超过 {MAX_PEAK}")
    if peak < 0.5:
        fail(f"峰值 {peak:.3f} 过小（应约 0.70）")
    if peak >= 0.999:
        fail("存在削波")
    if result["head_abs"] > 0.02 or result["tail_abs"] > 0.02:
        fail("首/尾采样未淡出（可能爆音）")
    if result["max_step"] > 0.35:
        fail(f"相邻采样最大跳变 {result['max_step']} 过大（可能爆音）")
    if result["bytes"] >= MAX_BYTES:
        fail("文件大小超限")
    return result


def print_report(results: list[dict]) -> bool:
    print()
    print("=" * 100)
    print("提示音自检报告 (44.1kHz / 16bit / mono PCM WAV, 峰值目标 -3dBFS)")
    print("=" * 100)
    header = f"{'文件':<12}{'时长':>8}{'采样率':>9}{'位深':>7}{'声道':>6}{'峰值':>8}{'dBFS':>8}{'RMS':>8}{'大小':>10}{'首/尾':>13}{'结论':>6}"
    print(header)
    print("-" * 100)
    all_ok = True
    for r in results:
        if "duration" not in r:
            print(f"{r['file']:<12}{'--':>8}  读取失败: {'; '.join(r['issues'])}")
            all_ok = False
            continue
        ok = r["ok"]
        all_ok = all_ok and ok
        print(
            f"{r['file']:<12}"
            f"{r['duration']:>7.3f}s"
            f"{r['sample_rate']:>9}"
            f"{r['sample_width_bits']:>6}b"
            f"{r['channels']:>6}"
            f"{r['peak']:>8.3f}"
            f"{r['peak_dbfs']:>8.2f}"
            f"{r['rms']:>8.3f}"
            f"{r['bytes']/1024:>9.1f}K"
            f"{r['head_abs']:>6.4f}/{r['tail_abs']:<6.4f}"
            f"{'PASS' if ok else 'FAIL':>6}"
        )
        for issue in r["issues"]:
            print(f"    ! {issue}")
    print("-" * 100)
    print(f"总体结论: {'全部通过 (PASS)' if all_ok else '存在失败项 (FAIL)'}")
    print("=" * 100)
    return all_ok


# --------------------------------------------------------------------------- #
# 入口
# --------------------------------------------------------------------------- #
def default_out_dir() -> Path:
    return Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"


def generate(out_dir: Path) -> list[Path]:
    written = []
    for name in SOUND_FILES:
        samples = SYNTHS[name]()
        path = out_dir / f"{name}.wav"
        write_wav(path, samples)
        written.append(path)
        print(f"[gen] {path}  ({path.stat().st_size / 1024:.1f} KB, {len(samples) / SAMPLE_RATE:.3f}s)")
    return written


def main(argv: list[str] | None = None) -> int:
    # Windows 控制台默认 GBK，统一用 UTF-8 输出，避免中文报告乱码。
    try:
        sys.stdout.reconfigure(encoding="utf-8")  # type: ignore[attr-defined]
        sys.stderr.reconfigure(encoding="utf-8")  # type: ignore[attr-defined]
    except (AttributeError, ValueError):
        pass
    parser = argparse.ArgumentParser(description="生成番茄专注内置提示音 WAV")
    parser.add_argument("--out", type=Path, default=None, help="输出目录（默认 app/src/main/res/raw）")
    parser.add_argument("--verify-only", action="store_true", help="仅自检，不重新生成")
    args = parser.parse_args(argv)

    out_dir = (args.out or default_out_dir()).resolve()
    print(f"[gen_sounds] 输出目录: {out_dir}")
    paths = [out_dir / f"{name}.wav" for name in SOUND_FILES]
    if not args.verify_only:
        generate(out_dir)
    else:
        print("[gen_sounds] --verify-only：跳过生成，直接自检")

    results = [verify_wav(p) for p in paths]
    ok = print_report(results)
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())