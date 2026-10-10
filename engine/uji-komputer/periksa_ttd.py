"""Validasi tanda tangan PDF dengan pyHanko (independen dari Lark).
python periksa_ttd.py [--longgar] berkas.pdf sertifikat.crt [sertifikat2.crt ...]
--longgar: izinkan berkas xref hybrid (mis. keluaran Microsoft Word); pyHanko menolaknya
dalam mode ketat sebagai pertahanan terhadap "shadow attack", bukan karena tanda tangannya cacat.
"""
import sys

from pyhanko.keys import load_cert_from_pemder
from pyhanko.pdf_utils.reader import PdfFileReader
from pyhanko.sign.validation import validate_pdf_signature
from pyhanko_certvalidator import ValidationContext

argumen = sys.argv[1:]
ketat = '--longgar' not in argumen
argumen = [a for a in argumen if a != '--longgar']
akar = [load_cert_from_pemder(p) for p in argumen[1:]]
with open(argumen[0], 'rb') as f:
    r = PdfFileReader(f, strict=ketat)
    gagal = 0
    for i, sig in enumerate(r.embedded_signatures):
        st = validate_pdf_signature(sig, ValidationContext(trust_roots=akar))
        print(f'ttd {i + 1}: {sig.field_name} intact={st.intact} valid={st.valid} trusted={st.trusted} '
              f'cakupan={st.coverage.name} perubahan={st.modification_level.name if st.modification_level else None} '
              f'subfilter={sig.sig_object.get("/SubFilter")} penanda={st.signing_cert.subject.human_friendly}')
        if not (st.intact and st.valid and st.trusted):
            gagal += 1
    print('jumlah ttd', len(r.embedded_signatures))
    sys.exit(1 if gagal or not r.embedded_signatures else 0)
