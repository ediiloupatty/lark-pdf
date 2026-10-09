# Render SVG/HTML ke PNG lewat Edge headless (mesin sama dengan Chrome).
#
#   powershell -ExecutionPolicy Bypass -File branding\sumber\render.ps1 <masukan> <keluaran.png> <lebar> [tinggi]
#
# SVG digambar lewat pembungkus HTML supaya bisa diskalakan ke ukuran apa pun
# tanpa kehilangan ketajaman; latar transparan dipertahankan.
param(
    [Parameter(Mandatory = $true)][string]$Masukan,
    [Parameter(Mandatory = $true)][string]$Keluaran,
    [Parameter(Mandatory = $true)][int]$Lebar,
    [int]$Tinggi = 0
)
$ErrorActionPreference = "Stop"
if ($Tinggi -le 0) { $Tinggi = $Lebar }

$edge = "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe"
if (-not (Test-Path $edge)) { $edge = "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe" }

$masukanPenuh = (Resolve-Path $Masukan).Path
$keluaranPenuh = [System.IO.Path]::GetFullPath($Keluaran)
$sumber = $masukanPenuh

if ($masukanPenuh.ToLower().EndsWith(".svg")) {
    $uri = ([System.Uri]$masukanPenuh).AbsoluteUri
    $html = "<!doctype html><html><head><meta charset='utf-8'><style>html,body{margin:0;background:transparent;overflow:hidden}img{display:block;width:${Lebar}px;height:${Tinggi}px}</style></head><body><img src='$uri'></body></html>"
    $sumber = Join-Path ([System.IO.Path]::GetTempPath()) ("render-" + [guid]::NewGuid().ToString("N") + ".html")
    Set-Content -Path $sumber -Value $html -Encoding utf8
}

$profil = Join-Path ([System.IO.Path]::GetTempPath()) ("edge-render-" + [guid]::NewGuid().ToString("N"))
# Start-Process menggabungkan argumen dengan spasi tanpa tanda kutip; path profil
# (C:\Users\edi loupatty\...) berisi spasi, jadi tiap nilai dikutip sendiri.
$argumen = '--headless=new --disable-gpu --hide-scrollbars --no-first-run ' +
    '--allow-file-access-from-files --default-background-color=00000000 ' +
    "--user-data-dir=`"$profil`" --window-size=$Lebar,$Tinggi " +
    "--screenshot=`"$keluaranPenuh`" `"$(([System.Uri]$sumber).AbsoluteUri)`""
$p = Start-Process -FilePath $edge -ArgumentList $argumen -Wait -PassThru -WindowStyle Hidden
Remove-Item -Recurse -Force $profil -ErrorAction SilentlyContinue
if ($sumber -ne $masukanPenuh) { Remove-Item $sumber -ErrorAction SilentlyContinue }
if (-not (Test-Path $keluaranPenuh)) { throw "Render gagal (kode $($p.ExitCode)): $Masukan" }
Write-Output "ok $Keluaran ${Lebar}x$Tinggi"
