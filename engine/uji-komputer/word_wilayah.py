# wilayah.py folder asli.pdf nama : render wilayah vektor (dari <nama>.wilayah) jadi <nama>_<h>_<i>.ppm
import sys, os, fitz
folder, asli, nama = sys.argv[1:4]
f = os.path.join(folder, nama + '.wilayah')
if not os.path.exists(f) or not open(f).read().strip():
    sys.exit(0)
d = fitz.open(asli)
for baris in open(f).read().split('\n'):
    h, i, x0, y0, x1, y1, w, t = baris.split('|')
    h = int(h); x0, y0, x1, y1 = map(float, (x0, y0, x1, y1))
    p = d[h]
    s = int(w) / (x1 - x0)
    pix = p.get_pixmap(matrix=fitz.Matrix(s, s), clip=fitz.Rect(x0, y0, x1, y1) * p.derotation_matrix if p.rotation else fitz.Rect(x0, y0, x1, y1), alpha=False)
    pix.save(os.path.join(folder, f'{nama}_{h}_{i}.ppm'))
