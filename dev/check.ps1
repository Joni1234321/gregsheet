# Runs a check inside the running game and saves its pictures: powershell -ExecutionPolicy Bypass -File dev\check.ps1 shared
# Checks (ClientCheck in the mod): screenshot (what the game shows now), shared (the shared machine tag), module (a module card and its name); an unknown name prints the list. Pictures go to build\checks\<name>.
param([Parameter(Mandatory)][string]$Name)
. (Join-Path $PSScriptRoot 'common.ps1')

$process = Get-RunningGame
if (-not $process) { Write-Host 'Monifactory is not running.'; exit 1 }
$agent, $classes = Get-PushAgent
$out = Join-Path $Root "build\checks\$Name"
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
& "$Java\bin\java.exe" -cp $classes HotPush check $process.ProcessId $agent $Name $out
exit $LASTEXITCODE
