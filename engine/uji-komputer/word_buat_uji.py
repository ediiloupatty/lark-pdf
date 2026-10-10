# Dokumen uji PDF -> Word: kop + logo transparan, garis ganda, daftar, tabel bergabung + arsir,
# foto, superskrip, dua kolom, halaman mendatar. Diekspor ke PDF oleh Word (COM) terpisah.
import sys
from docx import Document
from docx.enum.section import WD_ORIENT, WD_SECTION
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Pt, Cm, RGBColor
from PIL import Image, ImageDraw

keluar = sys.argv[1]
logo = Image.new('RGBA', (400, 400), (0, 0, 0, 0))
d = ImageDraw.Draw(logo)
d.ellipse((10, 10, 390, 390), fill=(30, 77, 140, 255))
d.polygon([(200, 70), (320, 300), (80, 300)], fill=(255, 196, 77, 255))
logo.save('logo.png')
foto = Image.new('RGB', (1200, 700))
px = foto.load()
for y in range(700):
    for x in range(1200):
        px[x, y] = (int(40 + 180 * x / 1200), int(90 + 120 * y / 700), 160)
ImageDraw.Draw(foto).rectangle((450, 200, 750, 500), fill=(240, 240, 230))
foto.save('foto.jpg', quality=90)

doc = Document()
st = doc.styles['Normal']
st.font.name = 'Calibri'
st.font.size = Pt(11)
sec = doc.sections[0]
sec.page_width, sec.page_height = Cm(21), Cm(29.7)
sec.left_margin = sec.right_margin = Cm(2.5)
sec.top_margin = sec.bottom_margin = Cm(2)


def para(teks='', rata=None, tebal=False, ukuran=None, setelah=6, sebelum=0):
    p = doc.add_paragraph()
    if teks:
        r = p.add_run(teks)
        r.bold = tebal
        if ukuran:
            r.font.size = Pt(ukuran)
    if rata is not None:
        p.alignment = rata
    p.paragraph_format.space_after = Pt(setelah)
    p.paragraph_format.space_before = Pt(sebelum)
    return p


def garisBawah(p, jenis='double', sz=6):
    pPr = p._p.get_or_add_pPr()
    b = OxmlElement('w:pBdr')
    e = OxmlElement('w:bottom')
    e.set(qn('w:val'), jenis)
    e.set(qn('w:sz'), str(sz))
    e.set(qn('w:space'), '1')
    e.set(qn('w:color'), '000000')
    b.append(e)
    pPr.append(b)


def mengambang(run, x_cm, y_cm):
    """Ubah gambar inline jadi anchor (di depan teks) pada posisi halaman."""
    inline = run._r.xpath('.//wp:inline')[0]
    anchor = OxmlElement('wp:anchor')
    for k, v in dict(distT='0', distB='0', distL='0', distR='0', simplePos='0', relativeHeight='2', behindDoc='0',
                     locked='0', layoutInCell='1', allowOverlap='1').items():
        anchor.set(k, v)
    sp = OxmlElement('wp:simplePos')
    sp.set('x', '0')
    sp.set('y', '0')
    anchor.append(sp)
    for tag, rel, val in (('wp:positionH', 'page', x_cm), ('wp:positionV', 'page', y_cm)):
        e = OxmlElement(tag)
        e.set('relativeFrom', rel)
        o = OxmlElement('wp:posOffset')
        o.text = str(int(val * 360000))
        e.append(o)
        anchor.append(e)
    for child in list(inline):
        if child.tag == qn('wp:extent'):
            anchor.append(child)
            anchor.append(OxmlElement('wp:wrapNone'))
        else:
            anchor.append(child)
    inline.getparent().replace(inline, anchor)


p = para('PEMERINTAH KOTA MANADO', WD_ALIGN_PARAGRAPH.CENTER, True, 14, 0)
run = p.add_run()
run.add_picture('logo.png', width=Cm(2.2))
mengambang(run, 2.6, 1.9)
para('DINAS KOMUNIKASI DAN INFORMATIKA', WD_ALIGN_PARAGRAPH.CENTER, True, 16, 0)
p = para('Jl. Balai Kota No. 1, Manado 95111 · Telp. (0431) 851 234', WD_ALIGN_PARAGRAPH.CENTER, False, 9.5, 4)
garisBawah(p)
para('NOTA DINAS', WD_ALIGN_PARAGRAPH.CENTER, True, 13, 2, 10)
para('Nomor: 045/DKI/X/2026', WD_ALIGN_PARAGRAPH.CENTER, False, None, 12)

p = para('', WD_ALIGN_PARAGRAPH.JUSTIFY)
p.add_run('Sehubungan dengan rencana ')
r = p.add_run('pembaruan jaringan')
r.italic = True
p.add_run(' di lingkungan Balai Kota, bersama ini kami sampaikan rincian kebutuhan perangkat dan jadwal pelaksanaan. '
          'Luas ruang server yang tersedia adalah 24 m')
r = p.add_run('2')
r.font.superscript = True
p.add_run(' dengan kapasitas daya 15 kVA. ')
r = p.add_run('Mohon perhatian khusus')
r.bold = True
r.font.color.rgb = RGBColor(0xC0, 0x39, 0x2B)
p.add_run(' pada jadwal pemadaman listrik yang ')
r = p.add_run('wajib')
r.underline = True
p.add_run(' dikoordinasikan dengan seluruh bidang.')

para('Hal-hal yang perlu disiapkan:', setelah=3)
for t in ['Daftar inventaris perangkat jaringan setiap lantai.',
          'Jadwal pemadaman listrik yang disepakati bersama bagian umum dan seluruh kepala bidang yang terkait dengan pekerjaan ini.',
          'Kontak penanggung jawab tiap bidang.']:
    p = doc.add_paragraph(t, style='List Bullet')
    p.paragraph_format.space_after = Pt(2)
for t in ['Survei lokasi', 'Pemasangan kabel', 'Uji coba']:
    p = doc.add_paragraph(t, style='List Number')
    p.paragraph_format.space_after = Pt(2)

para('Rincian anggaran:', sebelum=8, setelah=4)
tbl = doc.add_table(rows=5, cols=4)
tbl.style = 'Table Grid'
tbl.alignment = WD_TABLE_ALIGNMENT.CENTER
isi = [['No', 'Uraian', 'Jumlah', 'Biaya (Rp)'],
       ['1', 'Switch 24 port', '6', '18.000.000'],
       ['2', 'Kabel UTP Cat6 (roll)', '10', '12.500.000'],
       ['3', 'Access point', '8', '9.600.000'],
       ['', '', '', '40.100.000']]
for i, b in enumerate(isi):
    for j, t in enumerate(b):
        c = tbl.cell(i, j)
        c.text = t
        if i == 0:
            c.paragraphs[0].runs[0].bold = True
            tcPr = c._tc.get_or_add_tcPr()
            sh = OxmlElement('w:shd')
            sh.set(qn('w:val'), 'clear')
            sh.set(qn('w:fill'), 'D9E2F3')
            tcPr.append(sh)
a = tbl.cell(4, 0).merge(tbl.cell(4, 2))
a.paragraphs[0].text = 'Total'
a.paragraphs[0].alignment = WD_ALIGN_PARAGRAPH.RIGHT
a.paragraphs[0].runs[0].bold = True
for i, w in enumerate([Cm(1.2), Cm(7), Cm(2.5), Cm(4)]):
    for row in tbl.rows:
        row.cells[i].width = w

p = para('', WD_ALIGN_PARAGRAPH.CENTER, sebelum=10, setelah=2)
p.add_run().add_picture('foto.jpg', width=Cm(8))
p = para('Gambar 1. Denah ruang server', WD_ALIGN_PARAGRAPH.CENTER, setelah=10)
p.runs[0].italic = True
p.runs[0].font.size = Pt(9)

for t, s, tb in [('Manado, 10 Oktober 2026', 0, False), ('Kepala Dinas,', 40, False), ('Ir. Johanis Wenas, M.T.', 0, True),
                 ('NIP. 19700101 199503 1 002', 0, False)]:
    p = para(t, setelah=s, tebal=tb)
    p.paragraph_format.left_indent = Cm(9.5)
    if tb:
        p.runs[0].underline = True

s2 = doc.add_section(WD_SECTION.NEW_PAGE)
para('LAMPIRAN I: CATATAN TEKNIS', WD_ALIGN_PARAGRAPH.CENTER, True, 13, 10)
s3 = doc.add_section(WD_SECTION.CONTINUOUS)
c = OxmlElement('w:cols')
c.set(qn('w:num'), '2')
c.set(qn('w:space'), '567')
for old in s3._sectPr.xpath('./w:cols'):
    s3._sectPr.remove(old)
s3._sectPr.append(c)
teks = ('Jaringan baru memakai topologi bintang dengan satu switch inti di ruang server dan switch akses di setiap lantai. '
        'Semua kabel horizontal memakai UTP kategori enam yang diuji dengan alat sertifikasi sebelum diserahterimakan. ')
for i in range(6):
    para(f'{i + 1}. ' + teks * 2, WD_ALIGN_PARAGRAPH.JUSTIFY, setelah=6)

s4 = doc.add_section(WD_SECTION.NEW_PAGE)
s4.orientation = WD_ORIENT.LANDSCAPE
s4.page_width, s4.page_height = Cm(29.7), Cm(21)
for old in s4._sectPr.xpath('./w:cols'):
    old.set(qn('w:num'), '1')
para('LAMPIRAN II: JADWAL', WD_ALIGN_PARAGRAPH.LEFT, True, 13, 8)
t2 = doc.add_table(rows=4, cols=6)
t2.style = 'Table Grid'
for i in range(4):
    for j in range(6):
        if i == 0:
            t2.cell(i, j).text = 'Kegiatan' if j == 0 else 'Minggu ' + str(j)
        elif j == 0:
            t2.cell(i, j).text = ['', 'Survei', 'Kabel', 'Uji'][i]
        else:
            t2.cell(i, j).text = 'x' if (i + j) % 2 else ''
m = t2.cell(2, 3).merge(t2.cell(3, 3))
m.paragraphs[0].text = 'Libur'
doc.save(keluar)
print('ok')
