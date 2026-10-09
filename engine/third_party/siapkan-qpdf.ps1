# Mengunduh sumber qpdf + libjpeg-turbo sesuai qpdf.lock, memverifikasi SHA-256,
# lalu membangunnya statis per ABI dengan NDK yang sama dengan app:
#   third_party\qpdf\<abi>\lib\libqpdf.a, libjpeg.a, include-jpeg\
#   third_party\qpdf\include\qpdf\   (header publik qpdf, sama untuk semua ABI)
# Idempoten: ABI yang versinya sudah cocok dilewati. Dipanggil otomatis oleh
# tugas Gradle :engine:siapkanQpdf sebelum build.
param(
    [Parameter(Mandatory = $true)][string]$Sdk,
    [Parameter(Mandatory = $true)][string]$Ndk,
    [Parameter(Mandatory = $true)][string[]]$Abi,
    [string]$CMakeVersi = "3.22.1",
    [int]$Platform = 28
)
$ErrorActionPreference = "Stop"
# Lewat -File, "a,b,c" tiba sebagai satu teks.
$Abi = $Abi | ForEach-Object { $_ -split "," } | Where-Object { $_ }
$akar = $PSScriptRoot
$tujuan = Join-Path $akar "qpdf"
$baris = Get-Content (Join-Path $akar "qpdf.lock") | Where-Object { $_ -and -not $_.StartsWith("#") }
$susun = (($baris | Where-Object { $_.StartsWith("SUSUN ") }) -split "\s+")[1]
$paket = @{}
foreach ($b in ($baris | Where-Object { -not $_.StartsWith("SUSUN ") })) {
    $nama, $versi, $url, $sha = $b -split "\s+"
    $paket[$nama] = @{ Versi = $versi; Url = $url; Sha = $sha; Berkas = Split-Path $url -Leaf }
}
$cap = "susun $susun qpdf $($paket['qpdf'].Versi) jpeg $($paket['libjpeg-turbo'].Versi) ndk $Ndk"

$perlu = $Abi | Where-Object {
    $f = Join-Path $tujuan "$_\VERSI"
    -not ((Test-Path $f) -and ((Get-Content $f) -eq $cap) -and (Test-Path (Join-Path $tujuan "$_\lib\libqpdf.a")))
}
$lisensi = @("LICENSE-qpdf.txt", "NOTICE-qpdf.md", "LICENSE-libjpeg-turbo.md") | ForEach-Object { Join-Path $tujuan $_ }
if (-not $perlu -and -not ($lisensi | Where-Object { -not (Test-Path $_) })) { Write-Host "qpdf siap ($cap)"; exit 0 }

$cmake = Join-Path $Sdk "cmake\$CMakeVersi\bin\cmake.exe"
$ninja = Join-Path $Sdk "cmake\$CMakeVersi\bin\ninja.exe"
$ndkDir = Join-Path $Sdk "ndk\$Ndk"
$rantai = Join-Path $ndkDir "build\cmake\android.toolchain.cmake"
foreach ($p in @($cmake, $ninja, $rantai)) { if (-not (Test-Path $p)) { throw "Tidak ada: $p" } }

# Unduh + verifikasi + ekstrak sekali.
$unduhan = Join-Path $tujuan "unduhan"
$sumber = Join-Path $tujuan "sumber"
New-Item -ItemType Directory -Force $unduhan, $sumber | Out-Null
foreach ($nama in $paket.Keys) {
    $p = $paket[$nama]
    $arsip = Join-Path $unduhan $p.Berkas
    if (-not (Test-Path $arsip) -or ((Get-FileHash -Algorithm SHA256 $arsip).Hash.ToLower() -ne $p.Sha)) {
        Write-Host "$nama $($p.Versi): mengunduh $($p.Berkas)"
        Invoke-WebRequest -UseBasicParsing -Uri $p.Url -OutFile $arsip
        $hash = (Get-FileHash -Algorithm SHA256 $arsip).Hash.ToLower()
        if ($hash -ne $p.Sha) { Remove-Item $arsip; throw "SHA-256 $($p.Berkas) tidak cocok: dapat $hash, dikunci $($p.Sha)" }
    }
    $folder = Join-Path $sumber "$nama-$($p.Versi)"
    if (-not (Test-Path (Join-Path $folder "CMakeLists.txt"))) {
        if (Test-Path $folder) { Remove-Item -Recurse -Force $folder }
        tar -xzf $arsip -C $sumber
        if ($LASTEXITCODE -ne 0) { throw "tar gagal mengekstrak $($p.Berkas)" }
    }
}
$srcQpdf = (Join-Path $sumber "qpdf-$($paket['qpdf'].Versi)") -replace "\\", "/"
$srcJpeg = (Join-Path $sumber "libjpeg-turbo-$($paket['libjpeg-turbo'].Versi)") -replace "\\", "/"
# Lisensi ikut ditampilkan di app (Setelan > Tentang > Lisensi).
Copy-Item "$srcQpdf/LICENSE.txt" $lisensi[0] -Force
Copy-Item "$srcQpdf/NOTICE.md" $lisensi[1] -Force
Copy-Item "$srcJpeg/LICENSE.md" $lisensi[2] -Force

function Jalankan([string[]]$argumen) {
    & $cmake @argumen
    if ($LASTEXITCODE -ne 0) { throw "cmake gagal: $($argumen -join ' ')" }
}

foreach ($a in $perlu) {
    Write-Host "qpdf ($a): membangun"
    $bangun = (Join-Path $tujuan "bangun\$a") -replace "\\", "/"
    if (Test-Path $bangun) { Remove-Item -Recurse -Force $bangun }
    $pasang = "$bangun/pasang"
    # Info debug baris saja: nama fungsi + baris untuk laporan crash, tanpa membengkakkan .so.
    $umum = @(
        "-G", "Ninja", "-DCMAKE_MAKE_PROGRAM=$($ninja -replace '\\', '/')",
        "-DCMAKE_TOOLCHAIN_FILE=$($rantai -replace '\\', '/')",
        "-DANDROID_ABI=$a", "-DANDROID_PLATFORM=android-$Platform", "-DANDROID_STL=c++_static",
        "-DCMAKE_BUILD_TYPE=Release", "-DCMAKE_POSITION_INDEPENDENT_CODE=ON",
        "-DCMAKE_C_FLAGS=-gline-tables-only", "-DCMAKE_CXX_FLAGS=-gline-tables-only"
    )
    # SIMD x86_64 butuh NASM; ABI itu hanya untuk emulator, jadi tanpa SIMD.
    $simd = if ($a -eq "x86_64") { "OFF" } else { "ON" }
    Jalankan (@("-S", $srcJpeg, "-B", "$bangun/jpeg") + $umum + @(
        "-DENABLE_SHARED=OFF", "-DENABLE_STATIC=ON", "-DWITH_TURBOJPEG=OFF", "-DWITH_TOOLS=OFF",
        "-DWITH_TESTS=OFF", "-DWITH_SIMD=$simd", "-DCMAKE_INSTALL_PREFIX=$pasang"))
    Jalankan @("--build", "$bangun/jpeg", "--target", "install")
    Jalankan (@("-S", $srcQpdf, "-B", "$bangun/qpdf") + $umum + @(
        "-DBUILD_SHARED_LIBS=OFF", "-DBUILD_STATIC_LIBS=ON",
        "-DUSE_IMPLICIT_CRYPTO=OFF", "-DREQUIRE_CRYPTO_NATIVE=ON",
        "-DBUILD_DOC=OFF", "-DINSTALL_EXAMPLES=OFF", "-DINSTALL_PKGCONFIG=OFF", "-DINSTALL_CMAKE_PACKAGE=OFF",
        "-DLIBJPEG_H_PATH=$pasang/include", "-DLIBJPEG_LIB_PATH=$pasang/lib/libjpeg.a"))
    Jalankan @("--build", "$bangun/qpdf", "--target", "libqpdf")

    $folderAbi = Join-Path $tujuan $a
    if (Test-Path $folderAbi) { Remove-Item -Recurse -Force $folderAbi }
    New-Item -ItemType Directory -Force (Join-Path $folderAbi "lib") | Out-Null
    Copy-Item "$bangun/qpdf/libqpdf/libqpdf.a" (Join-Path $folderAbi "lib")
    Copy-Item "$pasang/lib/libjpeg.a" (Join-Path $folderAbi "lib")
    Copy-Item "$pasang/include" (Join-Path $folderAbi "include-jpeg") -Recurse
    $include = Join-Path $tujuan "include"
    if (Test-Path $include) { Remove-Item -Recurse -Force $include }
    New-Item -ItemType Directory -Force $include | Out-Null
    Copy-Item "$srcQpdf/include/qpdf" $include -Recurse
    Set-Content -Path (Join-Path $folderAbi "VERSI") -Value $cap -Encoding ascii
    Remove-Item -Recurse -Force $bangun
}
Write-Host "qpdf siap ($cap)"
