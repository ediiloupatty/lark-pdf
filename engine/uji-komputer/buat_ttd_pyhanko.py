"""PDF uji bertanda tangan aplikasi lain (pyHanko), untuk menguji pemeriksa tanda tangan Lark.
Jalankan di folder berisi uji-rsa.p12 dan uji-ec.p12 (app/src/test/resources/ttd). Hasil: satu.pdf (1 ttd),
dua.pdf (2 ttd berlapis). Lalu: LARK_UJI_PERIKSA=dua.pdf ./gradlew :app:testDebugUnitTest --tests "*PemeriksaTtdTest.pdfDariAplikasiLain"
"""
import pypdfium2 as pdfium
from pyhanko.sign import signers, fields
from pyhanko.sign.fields import SigSeedSubFilter
from pyhanko.pdf_utils.incremental_writer import IncrementalPdfFileWriter

d = pdfium.PdfDocument.new()
d.new_page(595, 842)
d.save('dasar.pdf')

def tanda(masuk, keluar, p12, nama, sub):
    signer = signers.SimpleSigner.load_pkcs12(p12, passphrase=b'uji')
    with open(masuk, 'rb') as f:
        w = IncrementalPdfFileWriter(f, strict=False)
        meta = signers.PdfSignatureMetadata(field_name=nama, subfilter=sub, reason='Uji pyHanko')
        with open(keluar, 'wb') as o:
            signers.sign_pdf(w, meta, signer=signer, output=o, new_field_spec=fields.SigFieldSpec(nama, box=(50, 50, 250, 110)))

tanda('dasar.pdf', 'satu.pdf', 'uji-rsa.p12', 'Sig1', SigSeedSubFilter.ADOBE_PKCS7_DETACHED)
tanda('satu.pdf', 'dua.pdf', 'uji-ec.p12', 'Sig2', SigSeedSubFilter.PADES)
print('ok')
