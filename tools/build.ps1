# Shared build entry point. ALL team members MUST build through this script so that
# Gradle invocations are serialized (a named mutex) and never run concurrently.
#
# Usage:
#   pwsh -NoProfile -File tools/build.ps1                      # compileDebugKotlin (default)
#   pwsh -NoProfile -File tools/build.ps1 -Task assembleDebug
#   pwsh -NoProfile -File tools/build.ps1 -Task testDebugUnitTest
#   pwsh -NoProfile -File tools/build.ps1 -Task lintDebug
#   pwsh -NoProfile -File tools/build.ps1 -Task assembleRelease
param(
    [ValidateSet('compileDebugKotlin', 'assembleDebug', 'assembleRelease', 'testDebugUnitTest', 'lintDebug', 'clean')]
    [string]$Task = 'compileDebugKotlin',
    [string[]]$ExtraArgs = @(),
    [int]$LockTimeoutSec = 1200
)

$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'D:\AndroidDev\jdk17'
$env:ANDROID_HOME = 'D:\AndroidDev\sdk'
$env:ANDROID_SDK_ROOT = 'D:\AndroidDev\sdk'
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"

$projectRoot = Split-Path -Parent $PSScriptRoot
$gradle = 'D:\AndroidDev\gradle-8.11.1\bin\gradle.bat'

$mutex = New-Object System.Threading.Mutex($false, 'Global\FocusTomatoGradleBuild')
$acquired = $false
try {
    $acquired = $mutex.WaitOne([TimeSpan]::FromSeconds($LockTimeoutSec))
    if (-not $acquired) { throw "Timed out waiting for the build lock after $LockTimeoutSec s" }
    Write-Output "[build] lock acquired: $Task"
    $argsList = @('--project-dir', $projectRoot, '--console=plain', '--stacktrace', $Task) + $ExtraArgs
    & $gradle @argsList
    $code = $LASTEXITCODE
    Write-Output "[build] gradle exit code: $code"
    exit $code
}
finally {
    if ($acquired) { $mutex.ReleaseMutex() }
    $mutex.Dispose()
}