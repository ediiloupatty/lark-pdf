# Dipanggil word_banding.ps1: buka tiap .docx di Word (cek bisa dibuka), ekspor ke PDF.
param([string]$Folder, [string[]]$Asli)
$ErrorActionPreference = 'Stop'
$w = New-Object -ComObject Word.Application
$w.Visible = $false
$w.DisplayAlerts = 0
try {
    foreach ($docx in Get-ChildItem $Folder -Filter *.docx) {
        $pdf = [IO.Path]::ChangeExtension($docx.FullName, '.hasil.pdf')
        $d = $w.Documents.Open($docx.FullName, $false, $true, $false)
        "$($docx.Name): halaman Word = $($d.ComputeStatistics(2))"
        $d.ExportAsFixedFormat($pdf, 17)
        $d.Close($false)
    }
} finally {
    $w.Quit()
}
