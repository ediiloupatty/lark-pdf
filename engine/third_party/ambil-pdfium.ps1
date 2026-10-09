# Mengunduh biner PDFium per ABI sesuai pdfium.lock, memverifikasi SHA-256,
# lalu menaruhnya di third_party\pdfium\<abi>\libpdfium.so (+ include\ sekali).
# Idempoten: ABI yang versinya sudah cocok dilewati. Dipanggil otomatis oleh
# tugas Gradle :engine:ambilPdfium sebelum build.
$ErrorActionPreference = "Stop"
$akar = $PSScriptRoot
$tujuan = Join-Path $akar "pdfium"
$baris = Get-Content (Join-Path $akar "pdfium.lock") | Where-Object { $_ -and -not $_.StartsWith("#") }

$rilis = ($baris | Where-Object { $_.StartsWith("RILIS ") }) -split "\s+"
$tag = $rilis[1]
$versi = $rilis[2]
$tagUrl = $tag -replace "/", "%2F"

foreach ($b in ($baris | Where-Object { -not $_.StartsWith("RILIS ") })) {
    $abi, $berkas, $sha = $b -split "\s+"
    $folderAbi = Join-Path $tujuan $abi
    $cap = Join-Path $folderAbi "VERSI"
    if ((Test-Path (Join-Path $folderAbi "libpdfium.so")) -and (Test-Path $cap) -and ((Get-Content $cap) -eq "$versi $sha")) {
        continue
    }

    $sementara = Join-Path ([System.IO.Path]::GetTempPath()) ("pdfium-" + [guid]::NewGuid().ToString("N"))
    New-Item -ItemType Directory -Force $sementara | Out-Null
    try {
        $tgz = Join-Path $sementara $berkas
        Write-Host "PDFium $versi ($abi): mengunduh $berkas"
        Invoke-WebRequest -UseBasicParsing -Uri "https://github.com/bblanchon/pdfium-binaries/releases/download/$tagUrl/$berkas" -OutFile $tgz
        $hash = (Get-FileHash -Algorithm SHA256 $tgz).Hash.ToLower()
        if ($hash -ne $sha) { throw "SHA-256 $berkas tidak cocok: dapat $hash, dikunci $sha" }

        $isi = Join-Path $sementara "isi"
        New-Item -ItemType Directory -Force $isi | Out-Null
        tar -xzf $tgz -C $isi
        if ($LASTEXITCODE -ne 0) { throw "tar gagal mengekstrak $berkas" }

        New-Item -ItemType Directory -Force $folderAbi | Out-Null
        Copy-Item (Join-Path $isi "lib\libpdfium.so") $folderAbi -Force
        $include = Join-Path $tujuan "include"
        if (Test-Path $include) { Remove-Item -Recurse -Force $include }
        Copy-Item (Join-Path $isi "include") $include -Recurse
        Copy-Item (Join-Path $isi "LICENSE") (Join-Path $tujuan "LICENSE") -Force
        Set-Content -Path $cap -Value "$versi $sha" -Encoding ascii
    }
    finally {
        Remove-Item -Recurse -Force $sementara -ErrorAction SilentlyContinue
    }
}
Write-Host "PDFium $versi siap di $tujuan"
