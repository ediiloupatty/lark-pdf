# Ekspor satu konsep logo ke semua ukuran yang dipakai app, Play, dan situs.
#
#   powershell -ExecutionPolicy Bypass -File branding\sumber\ekspor.ps1 [-Kode a-kilat]
#
# Sumber: branding\konsep\<kode>\{ikon,depan,latar,mono}.svg (dari buat_logo.py).
# Hasil:  branding\final\  (ikon Play, android-res, web) + salinan ke web\public\.
# Tiap lapisan digambar sekali di 1024 lewat Edge, lalu diperkecil bikubik —
# lebih tajam daripada membiarkan Edge menggambar di ukuran 48 px.
param([string]$Kode = "a-kilat")
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$akar = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$sumber = Join-Path $akar "branding\konsep\$Kode"
$final = Join-Path $akar "branding\final"
$render = Join-Path $PSScriptRoot "render.ps1"
if (-not (Test-Path $sumber)) { throw "Konsep tidak ada: $Kode (jalankan buat_logo.py dulu)" }

if (Test-Path $final) { Remove-Item -Recurse -Force $final }
New-Item -ItemType Directory -Force $final | Out-Null
$sementara = Join-Path $final "_1024"
New-Item -ItemType Directory -Force $sementara | Out-Null

foreach ($lapis in "ikon", "depan", "latar", "mono") {
    & powershell -ExecutionPolicy Bypass -File $render (Join-Path $sumber "$lapis.svg") (Join-Path $sementara "$lapis.png") 1024 | Out-Null
}

function Perkecil([string]$dari, [string]$ke, [int]$sisi) {
    $asal = [System.Drawing.Image]::FromFile($dari)
    try {
        $bmp = New-Object System.Drawing.Bitmap $sisi, $sisi, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
        $g = [System.Drawing.Graphics]::FromImage($bmp)
        $g.CompositingMode = [System.Drawing.Drawing2D.CompositingMode]::SourceCopy
        $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
        $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
        $atribut = New-Object System.Drawing.Imaging.ImageAttributes
        $atribut.SetWrapMode([System.Drawing.Drawing2D.WrapMode]::TileFlipXY)
        $g.DrawImage($asal, (New-Object System.Drawing.Rectangle 0, 0, $sisi, $sisi), 0, 0, $asal.Width, $asal.Height, [System.Drawing.GraphicsUnit]::Pixel, $atribut)
        New-Item -ItemType Directory -Force (Split-Path -Parent $ke) | Out-Null
        $bmp.Save($ke, [System.Drawing.Imaging.ImageFormat]::Png)
        $g.Dispose(); $bmp.Dispose()
    } finally { $asal.Dispose() }
}

# Ikon Play: 512 PNG 32-bit, persegi penuh (Play membulatkan sudutnya sendiri).
Copy-Item (Join-Path $sementara "ikon.png") (Join-Path $final "play-store-1024.png")
Perkecil (Join-Path $sementara "ikon.png") (Join-Path $final "play-store-512.png") 512

# Gambar fitur Play 1024x500 (memakai depan.svg konsep a-kilat); Play minta tanpa alfa: simpan 24-bit.
& powershell -ExecutionPolicy Bypass -File $render (Join-Path $PSScriptRoot "gambar-fitur.html") (Join-Path $sementara "fitur.png") 1024 500 | Out-Null
$fitur = [System.Drawing.Image]::FromFile((Join-Path $sementara "fitur.png"))
try {
    $bmp = New-Object System.Drawing.Bitmap $fitur.Width, $fitur.Height, ([System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.DrawImage($fitur, 0, 0, $fitur.Width, $fitur.Height)
    $bmp.Save((Join-Path $final "play-gambar-fitur-1024x500.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose(); $bmp.Dispose()
} finally { $fitur.Dispose() }

# Adaptive icon: lapisan 108 dp per density; minSdk 28 jadi tanpa PNG lama.
$density = [ordered]@{ "mdpi" = 108; "hdpi" = 162; "xhdpi" = 216; "xxhdpi" = 324; "xxxhdpi" = 432 }
$res = Join-Path $final "android-res"
foreach ($d in $density.Keys) {
    $sisi = $density[$d]
    Perkecil (Join-Path $sementara "depan.png") (Join-Path $res "mipmap-$d\ic_launcher_foreground.png") $sisi
    Perkecil (Join-Path $sementara "latar.png") (Join-Path $res "mipmap-$d\ic_launcher_background.png") $sisi
    Perkecil (Join-Path $sementara "mono.png") (Join-Path $res "mipmap-$d\ic_launcher_monochrome.png") $sisi
}
$xml = @"
<?xml version="1.0" encoding="utf-8"?>
<!-- Dihasilkan branding/sumber/ekspor.ps1 (konsep $Kode). Jangan sunting manual. -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />
</adaptive-icon>
"@
New-Item -ItemType Directory -Force (Join-Path $res "mipmap-anydpi-v26") | Out-Null
foreach ($nama in "ic_launcher.xml", "ic_launcher_round.xml") {
    # Tanpa BOM (Set-Content -Encoding utf8 di PowerShell 5.1 menulis BOM).
    [System.IO.File]::WriteAllText((Join-Path $res "mipmap-anydpi-v26\$nama"), $xml + "`n", (New-Object System.Text.UTF8Encoding $false))
}

# Situs: favicon, ikon PWA, apple-touch-icon.
$web = Join-Path $final "web"
New-Item -ItemType Directory -Force $web | Out-Null
Copy-Item (Join-Path $sumber "ikon.svg") (Join-Path $web "favicon.svg")
Perkecil (Join-Path $sementara "ikon.png") (Join-Path $web "favicon-32.png") 32
Perkecil (Join-Path $sementara "ikon.png") (Join-Path $web "apple-touch-icon.png") 180
Perkecil (Join-Path $sementara "ikon.png") (Join-Path $web "icon-192.png") 192
Perkecil (Join-Path $sementara "ikon.png") (Join-Path $web "icon-512.png") 512

Remove-Item -Recurse -Force $sementara
Set-Content -Path (Join-Path $final "KONSEP.txt") -Value "Konsep terekspor: $Kode ($(Get-Date -Format 'yyyy-MM-dd HH:mm'))" -Encoding utf8

$publik = Join-Path $akar "web\public"
if (Test-Path $publik) {
    New-Item -ItemType Directory -Force (Join-Path $publik "img") | Out-Null
    Copy-Item (Join-Path $web "favicon.svg"), (Join-Path $web "favicon-32.png"), (Join-Path $web "apple-touch-icon.png") $publik -Force
    Copy-Item (Join-Path $web "icon-192.png"), (Join-Path $web "icon-512.png") (Join-Path $publik "img") -Force
    Copy-Item (Join-Path $web "favicon.svg") (Join-Path $publik "img\logo.svg") -Force
}
Write-Output "ekspor $Kode selesai -> $final"
