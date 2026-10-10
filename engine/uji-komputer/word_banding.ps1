# Uji PDF -> Word di komputer, ujung ke ujung:
#   struktur (word.sh) -> DOCX (uji JVM TataWordTest, LARK_UJI_WORD) -> render wilayah vektor (PyMuPDF)
#   -> DOCX lagi -> buka di Word (COM) + ekspor PDF -> PNG asli|hasil berdampingan.
# Pakai (PowerShell): engine\uji-komputer\word_banding.ps1 -Pdf a.pdf,b.pdf
# Hasil di engine\uji-komputer\alat\word (gitignored): <nama>.docx, <nama>.hasil.pdf, b_<nama>_<hal>.png.
# Butuh: Microsoft Word, Python + PyMuPDF + Pillow, Git Bash, MSYS2 (lihat word.sh).
param([string[]]$Pdf)
$ErrorActionPreference = 'Continue'
$S = $PSScriptRoot
$U = "$S\alat\word"
New-Item -ItemType Directory -Force $U | Out-Null
function Nama($p) { [IO.Path]::GetFileNameWithoutExtension($p) -replace '[^A-Za-z0-9]', '' }
foreach ($p in $Pdf) {
    $n = Nama $p
    & 'C:\Program Files\Git\bin\bash.exe' -c "'$($S -replace '\\','/')/word.sh' '$($p -replace '\\','/')' '$($U -replace '\\','/')/$n.txt' '$($U -replace '\\','/')/$n'"
}
Push-Location "$S\..\.."
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:LARK_UJI_WORD = $U
.\gradlew.bat :app:testDebugUnitTest --tests "com.larkpdf.app.data.word.*" --rerun -q 2>&1 | Select-Object -Last 8
foreach ($p in $Pdf) { python "$S\word_wilayah.py" $U $p (Nama $p) }
.\gradlew.bat :app:testDebugUnitTest --tests "com.larkpdf.app.data.word.*" --rerun -q 2>&1 | Select-Object -Last 8
Pop-Location
Get-ChildItem $U -Filter *.hasil.pdf | Remove-Item
& "$S\word_buka.ps1" -Folder $U
foreach ($p in $Pdf) {
    $n = Nama $p
    python "$S\word_banding.py" $p "$U\$n.hasil.pdf" "$U\b_$n"
}
