# Sends code and button text changes into the running game, without a restart.
. (Join-Path $PSScriptRoot 'common.ps1')

$process = Get-RunningGame
if (-not $process) { Write-Host 'Monifactory is not running. Use install.ps1 instead.'; exit 1 }
$installed = Get-InstalledJar
if ($installed.Name -notlike '*-ours.*') { Write-Host 'The game is running the original mod. Close it and run install.ps1 first.'; exit 1 }
$jar = Build-Mod

# What this exact game session is running: the installed file at first, then whatever was pushed last.
$state = Join-Path $Root '.tools\hotpush'
New-Item -ItemType Directory -Force $state | Out-Null
$running = Join-Path $state "running-$($process.ProcessId)-$($process.CreationDate.Ticks).jar"
if (-not (Test-Path $running)) {
    Get-ChildItem $state -Filter 'running-*.jar' | Remove-Item
    Copy-Item $installed.FullName $running
}

$classes = Join-Path $state 'classes'
$agent = Join-Path $state 'agent.jar'
& "$Java\bin\javac.exe" -d $classes (Join-Path $PSScriptRoot 'hotpush\HotPush.java') (Join-Path $PSScriptRoot 'hotpush\HotPushAgent.java')
if ($LASTEXITCODE -ne 0) { throw 'Could not build the push tool.' }
# A running game keeps the agent file open, so it is only written once.
if (-not (Test-Path $agent)) {
    & "$Java\bin\jar.exe" cfm $agent (Join-Path $PSScriptRoot 'hotpush\manifest.txt') -C $classes .
    if ($LASTEXITCODE -ne 0) { throw 'Could not package the push tool.' }
}

& "$Java\bin\java.exe" -cp $classes HotPush $process.ProcessId $agent $running $jar
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-LiveText
if (-not (Test-LiveTextOn)) { Write-Host "For button text: switch on '$TextPackName' once in the game, under Options > Resource Packs." }
Write-Host 'To keep these changes after a restart, run install.ps1 once the game is closed.'
