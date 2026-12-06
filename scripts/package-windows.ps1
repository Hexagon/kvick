# Puts the Windows build in out/: kvick-<version>-windows.zip (the app folder), kvick-<version>-windows.msi and
# SHA256SUMS-windows. Run after ./gradlew :desktop:createDistributable :desktop:packageMsi. Used by ci.yml (so it is
# tested on every push) and release.yml.
param([Parameter(Mandatory)][string]$Version)
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force out | Out-Null
Compress-Archive -Force -Path desktop/build/compose/binaries/main/app/Kvick -DestinationPath "out/kvick-$Version-windows.zip"
$msi = Get-ChildItem desktop/build/compose/binaries/main/msi/*.msi | Select-Object -First 1
Copy-Item $msi.FullName "out/kvick-$Version-windows.msi"
# Hash first, then write: writing inside the pipeline would list (and lock) the sums file itself.
$sums = Get-ChildItem out -File | Where-Object Name -ne 'SHA256SUMS-windows' |
    ForEach-Object { "{0}  {1}" -f (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLower(), $_.Name }
Set-Content -Encoding ascii -Path out/SHA256SUMS-windows -Value $sums
Get-Content out/SHA256SUMS-windows
