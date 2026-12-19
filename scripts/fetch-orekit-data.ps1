# Downloads the official Orekit reference data (leap seconds, Earth orientation parameters)
# into ./orekit-data. Run it once, then again every few months: Earth orientation data ages.
# PowerShell equivalent of fetch-orekit-data.sh, for Windows PowerShell 5.1 and PowerShell 7+.
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'   # the progress bar makes Invoke-WebRequest very slow in 5.1
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root 'orekit-data'
$url = 'https://gitlab.orekit.org/orekit/orekit-data/-/archive/main/orekit-data-main.zip'

$tmp = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetRandomFileName())
New-Item -ItemType Directory -Path $tmp | Out-Null
try {
    $zip = Join-Path $tmp 'orekit-data.zip'
    Write-Host "Downloading $url"
    # gitlab.orekit.org sits behind an anti-bot filter (Anubis) that answers browser-like user agents,
    # such as PowerShell's default one, with an HTML challenge page instead of the zip.
    Invoke-WebRequest -Uri $url -OutFile $zip -UseBasicParsing -UserAgent 'fetch-orekit-data'
    Expand-Archive -Path $zip -DestinationPath $tmp

    if (Test-Path $target) {
        Remove-Item -Recurse -Force $target
    }
    Move-Item -Path (Join-Path $tmp 'orekit-data-main') -Destination $target
    Write-Host "Orekit data ready in $target"
}
finally {
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
