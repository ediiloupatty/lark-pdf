# word_banding.py asli.pdf hasil.pdf awalan -> awalan_<n>.png (kiri asli, kanan hasil Word)
import sys
import fitz
from PIL import Image

asli, hasil, awalan = sys.argv[1:4]
a = fitz.open(asli)
b = fitz.open(hasil)
print('halaman asli', a.page_count, 'hasil', b.page_count)
for i in range(max(a.page_count, b.page_count)):
    gambar = []
    for d in (a, b):
        if i < d.page_count:
            p = d[i].get_pixmap(dpi=60)
            gambar.append(Image.frombytes('RGB', (p.width, p.height), p.samples))
        else:
            gambar.append(Image.new('RGB', (10, 10), (255, 0, 0)))
    w = sum(g.width for g in gambar) + 10
    h = max(g.height for g in gambar)
    k = Image.new('RGB', (w, h), (120, 120, 120))
    x = 0
    for g in gambar:
        k.paste(g, (x, 0))
        x += g.width + 10
    k.save(f'{awalan}_{i}.png')
