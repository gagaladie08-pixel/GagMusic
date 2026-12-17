"""Fiche artiste — trois états dessinés dans le cadre validé.

Mesures reprises du code et de la police :
  « Artistes » à 23 dp = 102 dp ; reste 172 dp avec quatre icônes de 40 dp
  « Aya Nakamura » à 23 dp = 189 dp  -> ne rentre pas avec quatre icônes (172 dp)
  « Aya Nakamura » à 19 dp = 155 dp  -> rentre avec quatre icônes, ou à 23 dp avec trois
  onglets texte : TITRES 32 + ALBUMS 40 + ÉCOUTES 45 + À PROPOS 48 = 165 dp + 4 marges = 261 dp
"""
from PIL import Image, ImageDraw, ImageFont

P, SEC, GLOW, BG, SURF, TXT, TXT2, ACC = ("#FF006E", "#00B4FF", "#BD00FF", "#050510", "#0D0D2B",
                                          "#F0F0FF", "#A0A0C0", "#00FFF0")
SRC = "/home/user/GagMusic/app/src/main/res/font/"
TITLE, BODY = SRC + "orbitron.ttf", SRC + "rajdhani.ttf"
S, W, H = 2, 360, 800


def f(p, s):
    return ImageFont.truetype(p, int(round(s * S)))


def fit(p, s, size, max_w, floor=8):
    size = float(size)
    while size > floor and f(p, size).getlength(s) / S > max_w:
        size -= .5
    return f(p, size)


def t(d, xy, s, font, fill, anchor="la"):
    d.text((xy[0] * S, xy[1] * S), s, font=font, fill=fill, anchor=anchor)


# ------------------------------------------------------------------ icônes
import math


def ico_play(d, cx, cy, r=7, col=P, filled=True):
    pts = [((cx - r * .55) * S, (cy - r) * S), ((cx + r) * S, cy * S), ((cx - r * .55) * S, (cy + r) * S)]
    if filled:
        d.polygon(pts, fill=col)
    else:
        d.polygon(pts, outline=col, width=2 * S)


def ico_shuffle(d, cx, cy, r=7, col=P):
    d.line([(cx - r) * S, (cy - r * .7) * S, (cx + r * .5) * S, (cy + r * .7) * S], fill=col, width=2 * S)
    d.line([(cx - r) * S, (cy + r * .7) * S, (cx + r * .5) * S, (cy - r * .7) * S], fill=col, width=2 * S)


def ico_kebab(d, cx, cy, col=TXT):
    for dy in (-5.5, 0, 5.5):
        d.ellipse([(cx - 1.7) * S, (cy + dy - 1.7) * S, (cx + 1.7) * S, (cy + dy + 1.7) * S], fill=col)


def ico_search(d, cx, cy, r=6.5, col=TXT):
    d.ellipse([(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S], outline=col, width=2 * S)
    d.line([(cx + r * .72) * S, (cy + r * .72) * S, (cx + r * 1.5) * S, (cy + r * 1.5) * S], fill=col, width=2 * S)


def ico_sort(d, cx, cy, col=TXT):
    for i, w in enumerate((11, 7, 3)):
        y = cy - 5 + i * 5
        d.line([(cx - 5.5) * S, y * S, (cx - 5.5 + w) * S, y * S], fill=col, width=2 * S)


def ico_back(d, cx, cy, col=TXT):
    d.line([(cx + 4.5) * S, (cy - 6) * S, (cx - 4.5) * S, cy * S], fill=col, width=2 * S)
    d.line([(cx + 4.5) * S, (cy + 6) * S, (cx - 4.5) * S, cy * S], fill=col, width=2 * S)


def ico_disc(d, cx, cy, col=TXT):
    d.ellipse([(cx - 7) * S, (cy - 7) * S, (cx + 7) * S, (cy + 7) * S], outline=col, width=2 * S)
    d.ellipse([(cx - 2.4) * S, (cy - 2.4) * S, (cx + 2.4) * S, (cy + 2.4) * S], fill=col)


def ico_gear(d, cx, cy, col=TXT):
    d.ellipse([(cx - 6) * S, (cy - 6) * S, (cx + 6) * S, (cy + 6) * S], outline=col, width=2 * S)
    for k in range(6):
        a = k * math.pi / 3
        d.line([(cx + 6 * math.cos(a)) * S, (cy + 6 * math.sin(a)) * S,
                (cx + 8.6 * math.cos(a)) * S, (cy + 8.6 * math.sin(a)) * S], fill=col, width=2 * S)


def ico_chevron(d, cx, cy, down=True, col=TXT2):
    s = 1 if down else -1
    d.line([(cx - 4.5) * S, (cy - 2 * s) * S, cx * S, (cy + 2.5 * s) * S], fill=col, width=2 * S)
    d.line([(cx + 4.5) * S, (cy - 2 * s) * S, cx * S, (cy + 2.5 * s) * S], fill=col, width=2 * S)


def initials(d, x, y, r, name, fill="#241436"):
    d.ellipse([(x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S], fill=fill)
    t(d, (x, y), "".join(p[0] for p in name.split()[:2]).upper(), fit(TITLE, "AN", r * .6, r * 1.7), TXT, anchor="mm")


def screen():
    img = Image.new("RGB", (W * S, H * S), BG)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([2 * S, 2 * S, (W - 2) * S, (H - 2) * S], radius=12 * S, outline="#1b1b2d", width=2 * S)
    return img, d


def brand(d):
    t(d, (20, 12), "GagMusic", f(TITLE, 17), TXT)
    t(d, (20, 33), "LOCAL / CYBER NOVA", f(BODY, 10), ACC)
    d.ellipse([288 * S, 8 * S, 324 * S, 44 * S], outline="#22223a", width=2 * S)
    d.ellipse([324 * S, 8 * S, 352 * S, 44 * S], outline="#22223a", width=2 * S)
    ico_disc(d, 306, 26)
    ico_gear(d, 334, 26)
    d.line([0, 52 * S, W * S, 52 * S], fill=P)


def header(d, title, subtitle, icons, back=False, size=23):
    x = 20
    if back:
        ico_back(d, 22, 78)
        x = 42
    avail = (W - 8) - 40 * len(icons) - x - 8
    font = fit(TITLE, title, size, avail)
    t(d, (x, 62), title, font, TXT)
    cx = W - 8 - 40 * len(icons) + 20
    for draw in icons:
        draw(d, cx, 78)
        cx += 40
    t(d, (20, 96), subtitle, fit(BODY, subtitle, 13, W - 40), TXT2)
    d.line([0, 120 * S, W * S, 120 * S], fill="#202038")


def track(d, y, index, title, sub, current=False, h=58):
    d.line([20 * S, (y + h - 1) * S, W * S, (y + h - 1) * S], fill="#0e0e1c")
    t(d, (20, y + h / 2 - 8), f"{index:02d}", f(BODY, 14), ACC if current else TXT2)
    if current:
        ico_play(d, 66, y + h / 2, 6.5, ACC, filled=True)
    else:
        ico_play(d, 66, y + h / 2, 6.5, "#5a5a7a")
    t(d, (84, y + h / 2 - 16), title, fit(BODY, title, 16, 226), TXT if not current else ACC)
    t(d, (84, y + h / 2 + 2), sub, fit(BODY, sub, 12.5, 230), TXT2)
    t(d, (W - 22, y + h / 2), "›", f(BODY, 19), TXT2, anchor="rm")


# =======================================================  A · liste numérotée
imgA, d = screen()
brand(d)
header(d, "Aya Nakamura", "63 titres · 9 sorties · 2016—2024", [
    lambda dd, x, y: ico_play(dd, x, y, 7, P),
    lambda dd, x, y: ico_shuffle(dd, x, y, 7, P),
    lambda dd, x, y: ico_kebab(dd, x, y),
], back=True, size=21)
rows = [("Djadja", "Nakamura · 2018 · 3:51", True), ("Copines", "Nakamura · 2018 · 3:18", False),
        ("Pookie", "Nakamura · 2018 · 3:02", False), ("Oumou Sangaré", "Aya · 2020 · 3:44", False),
        ("Plus jamais", "Aya · 2020 · 3:20", False), ("Bob Marley", "Aya · 2020 · 2:57", False),
        ("Jolie nana", "Aya · 2020 · 2:31", False), ("Yatana", "Aya · 2020 · 3:12", False),
        ("Champion", "Nakamura · 2018 · 3:40", False)]
y = 126
for i, (tt, sb, cur) in enumerate(rows, 1):
    track(d, y, i, tt, sb, cur)
    y += 58
t(d, (20, y + 10), "Liste complète : 63 titres, tous les albums mélangés.", f(BODY, 11), ACC)
t(d, (20, y + 26), "L'onglet ALBUMS garde les sorties, plus bas.", f(BODY, 11), TXT2)
t(d, (20, y + 42), "La ligne jouée est en rose ; le triangle lit le titre.", f(BODY, 11), TXT2)

# =======================================================  B · onglets
imgB, d = screen()
brand(d)
header(d, "Aya Nakamura", "63 titres · 9 sorties · 2016—2024", [
    lambda dd, x, y: ico_play(dd, x, y, 7, P),
    lambda dd, x, y: ico_shuffle(dd, x, y, 7, P),
    lambda dd, x, y: ico_search(dd, x, y),
    lambda dd, x, y: ico_sort(dd, x, y),
], back=True, size=19)
# barre d'onglets texte, soulignée
labels = ("TITRES", "ALBUMS", "ÉCOUTES", "À PROPOS")
x = 20
for i, lab in enumerate(labels):
    w = f(BODY, 12).getlength(lab) / S
    t(d, (x, 132), lab, f(BODY, 12), P if i == 0 else TXT2)
    if i == 0:
        d.rectangle([x * S, 150 * S, (x + w) * S, 152 * S], fill=P)
    x += w + 24
d.line([0, 166 * S, W * S, 166 * S], fill="#202038")
y = 174
for i, (tt, sb, cur) in enumerate(rows[:9], 1):
    track(d, y, i, tt, sb, cur)
    y += 58
t(d, (20, y + 10), "Quatre onglets : 165 dp de texte + 4 marges = 261 dp, ça tient.", f(BODY, 11), ACC)
t(d, (20, y + 26), "Le nom passe à 19 dp pour laisser quatre icônes à droite.", f(BODY, 11), TXT2)
t(d, (20, y + 42), "À PROPOS reprend bio, notes et crédits d'une seule page.", f(BODY, 11), TXT2)

# =======================================================  C · à propos ouvert
imgC, d = screen()
brand(d)
header(d, "Aya Nakamura", "63 titres · 9 sorties · 2016—2024", [
    lambda dd, x, y: ico_play(dd, x, y, 7, P),
    lambda dd, x, y: ico_shuffle(dd, x, y, 7, P),
    lambda dd, x, y: ico_search(dd, x, y),
    lambda dd, x, y: ico_sort(dd, x, y),
], back=True, size=19)
x = 20
for i, lab in enumerate(labels):
    w = f(BODY, 12).getlength(lab) / S
    t(d, (x, 132), lab, f(BODY, 12), P if i == 3 else TXT2)
    if i == 3:
        d.rectangle([x * S, 150 * S, (x + w) * S, 152 * S], fill=P)
    x += w + 24
d.line([0, 166 * S, W * S, 166 * S], fill="#202038")
# portrait au centre, bio trois lignes, crédits, notes
initials(d, W / 2, 228, 46, "Aya Nakamura", "#2f1a47")
t(d, (W / 2, 292), "À propos", f(TITLE, 16), TXT, anchor="mm")
for i, w in enumerate((300, 288, 220)):
    d.rectangle([20 * S, (312 + i * 20) * S, (20 + w) * S, (326 + i * 20) * S], fill="#191930")
t(d, (W / 2, 384), "Lire la suite", f(BODY, 12), ACC, anchor="mm")
d.line([20 * S, 404 * S, (W - 20) * S, 404 * S], fill="#191930")
t(d, (20, 416), "Source · Wikipédia (fr) · consulté le 3 novembre", f(BODY, 11), TXT2)
t(d, (20, 442), "MES NOTES", f(BODY, 12), ACC)
d.rounded_rectangle([20 * S, 458 * S, (W - 20) * S, 512 * S], radius=6 * S, fill="#0d0d1c")
t(d, (30, 466), "« Vue au Zénith en 2023. À réécouter. »", f(BODY, 12), TXT)
t(d, (20, 526), "CRÉDITS DES IMAGES", f(BODY, 12), ACC)
t(d, (20, 544), "Portrait · Wikimedia Commons · CC BY-SA", f(BODY, 11), TXT2)
d.rounded_rectangle([20 * S, 574 * S, (W - 20) * S, 610 * S], radius=6 * S, outline="#2a2a44")
t(d, (W / 2, 592), "Écrire une note", f(BODY, 12), TXT, anchor="mm")
t(d, (20, 634), "Tout ce qui était empilé sur la page principale tient ici,", f(BODY, 11), ACC)
t(d, (20, 650), "et seulement ici : la liste des titres reste intacte derrière.", f(BODY, 11), TXT2)

CAP = 150
sheet = Image.new("RGB", ((W * 3 + 60) * S, (H + CAP) * S), "#06060b")
for i, im in enumerate((imgA, imgB, imgC)):
    sheet.paste(im, ((i * (W + 20) + 10) * S, 8 * S))
dd = ImageDraw.Draw(sheet)


def cap(i, title, lines):
    x, yy = (i * (W + 20) + 12) * S, H * S + 34
    dd.text((x, yy), title, font=f(TITLE, 11), fill=TXT)
    yy += int(21 * S)
    for line in lines:
        dd.text((x, yy), line, font=f(BODY, 10.5), fill="#9aa0c8")
        yy += int(14.5 * S)


cap(0, "A  LISTE", ["Tous les titres, albums", "mélangés, numérotés.", "Le plus simple."])
cap(1, "B  ONGLETS", ["Quatre onglets texte.", "Titres / Albums /", "Écoutes / À propos."])
cap(2, "C  À PROPOS", ["Bio, source, notes et", "crédits réunis : plus", "rien n'écrase les titres."])
sheet.save("/home/user/GagMusic/docs/maquettes/fiche-artiste-detail.png")
print(sheet.size)
