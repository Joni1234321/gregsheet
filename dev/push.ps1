# Sends code, button text and web page changes into the running game, without a restart.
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
    # When the game closes, what it was running goes into the mods folder, so the next start has it.
    # Started through WMI so it outlives this script and the terminal that ran it.
    $watch = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$(Join-Path $PSScriptRoot 'install-on-exit.ps1')`" -GameId $($process.ProcessId) -Running `"$running`" -GameDir `"$Game`""
    Invoke-CimMethod Win32_Process -MethodName Create -Arguments @{ CommandLine = "`"$PSHOME\powershell.exe`" $watch" } | Out-Null
}

# The agent jar is named after its sources: a game that loaded one keeps it open, and a changed agent needs a new file.
$hashes = (Get-ChildItem (Join-Path $PSScriptRoot 'hotpush') -File | Sort-Object Name | Get-FileHash).Hash -join ''
$hash = (Get-FileHash -InputStream ([IO.MemoryStream]::new([Text.Encoding]::ASCII.GetBytes($hashes)))).Hash.Substring(0, 12)
$classes = Join-Path $state 'classes'
$agent = Join-Path $state "agent-$hash.jar"
& "$Java\bin\javac.exe" -d $classes (Join-Path $PSScriptRoot 'hotpush\HotPush.java') (Join-Path $PSScriptRoot 'hotpush\HotPushAgent.java')
if ($LASTEXITCODE -ne 0) { throw 'Could not build the push tool.' }
if (-not (Test-Path $agent)) {
    & "$Java\bin\jar.exe" cfm $agent (Join-Path $PSScriptRoot 'hotpush\manifest.txt') -C $classes .
    if ($LASTEXITCODE -ne 0) { throw 'Could not package the push tool.' }
    Get-ChildItem $state -Filter 'agent*.jar' | Where-Object FullName -ne $agent | Remove-Item -ErrorAction SilentlyContinue
}

# Text and web pages go into the pack first, so the game finds the new text when the push reloads it.
Write-LiveText
& "$Java\bin\java.exe" -cp $classes HotPush $process.ProcessId $agent $running $jar
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
if (-not (Test-LiveTextOn)) { Write-Host "For button text and web pages: switch on '$TextPackName' once in the game, under Options > Resource Packs, then restart." }
Write-Host 'This version is put into the mods folder by itself when the game closes.'
