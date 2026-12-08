"""Les deux écrans Artistes dessinés dans le cadre exact demandé.

Cadre demandé :
  GagMusic · LOCAL/CYBER NOVA            ◉  ⚙
  ─────────────────────────────────────
  Bibliothèque                 ▶  ⤨  ⌕  ≡
  931 morceaux · 52 h 25 min
  ─────────────────────────────────────
  01  ▸ Titre du premier morceau…
"""
from PIL import Image, ImageDraw, ImageFont

P, SEC, GLOW, BG, SURF, TXT, TXT2, ACC = ("#FF006E", "#00B4FF", "#BD00FF", "#050510", "#0D0D2B",
                                          "#F0F0FF", "#A0A0C0", "#00FFF0")
SRC = "/home/user/GagMusic/app/src/main/res/font/"
TITLE, BODY = SRC + "orbitron.ttf", SRC + "rajdhani.ttf"
S = 2
W, H = 360, 800


def f(path, size):
    return ImageFont.truetype(path, int(round(size * S)))


def t(d, xy, s, font, fill, anchor="la"):
    d.text((xy[0] * S, xy[1] * S), s, font=font, fill=fill, anchor=anchor)


def fitw(path, text, size, max_w, floor=9):
    size = float(size)
    while size > floor and f(path, size).getlength(text) / S > max_w:
        size -= .5
    return f(path, size)


# ------------------------------------------------------------------ icônes tracées
def ico_play(d, cx, cy, r=7, col=P, filled=True):
    if filled:
        d.polygon([((cx - r * .55) * S, (cy - r) * S), ((cx + r) * S, cy * S), ((cx - r * .55) * S, (cy + r) * S)], fill=col)
    else:
        d.polygon([((cx - r * .55) * S, (cy - r) * S), ((cx + r) * S, cy * S), ((cx - r * .55) * S, (cy + r) * S)], outline=col, width=2 * S)


def ico_shuffle(d, cx, cy, r=7, col=P):
    # deux flèches croisées, la vraie forme de ⤨
    d.line([(cx - r) * S, (cy - r * .7) * S, (cx + r * .55) * S, (cy + r * .7) * S], fill=col, width=2 * S)
    d.line([(cx - r) * S, (cy + r * .7) * S, (cx + r * .55) * S, (cy - r * .7) * S], fill=col, width=2 * S)
    d.line([(cx + r * .45) * S, (cy - r * .95) * S, (cx + r) * S, (cy - r * .7) * S, (cx + r) * S, (cy - r * .2) * S], fill=col, width=2 * S)
    d.line([(cx + r * .45) * S, (cy + r * .95) * S, (cx + r) * S, (cy + r * .7) * S, (cx + r) * S, (cy + r * .2) * S], fill=col, width=2 * S)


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


def ico_kebab(d, cx, cy, col=TXT):
    for dy in (-5.5, 0, 5.5):
        d.ellipse([(cx - 1.7) * S, (cy + dy - 1.7) * S, (cx + 1.7) * S, (cy + dy + 1.7) * S], fill=col)


def ico_palette(d, cx, cy, col=ACC):
    d.ellipse([(cx - 7) * S, (cy - 7) * S, (cx + 7) * S, (cy + 7) * S], outline=col, width=2 * S)
    d.ellipse([(cx - 2) * S, (cy - 2) * S, (cx + 2) * S, (cy + 2) * S], fill=col)


def ico_disc(d, cx, cy, col=TXT):
    d.ellipse([(cx - 7) * S, (cy - 7) * S, (cx + 7) * S, (cy + 7) * S], outline=col, width=2 * S)
    d.ellipse([(cx - 2.4) * S, (cy - 2.4) * S, (cx + 2.4) * S, (cy + 2.4) * S], fill=col)


def ico_gear(d, cx, cy, col=TXT):
    d.ellipse([(cx - 6) * S, (cy - 6) * S, (cx + 6) * S, (cy + 6) * S], outline=col, width=2 * S)
    d.ellipse([(cx - 2.2) * S, (cy - 2.2) * S, (cx + 2.2) * S, (cy + 2.2) * S], fill=col)
    for k in range(6):
        import math
        a = k * math.pi / 3
        d.line([(cx + 6 * math.cos(a)) * S, (cy + 6 * math.sin(a)) * S,
                (cx + 8.6 * math.cos(a)) * S, (cy + 8.6 * math.sin(a)) * S], fill=col, width=2 * S)


def initials(d, x, y, r, name, fill="#241436"):
    d.ellipse([(x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S], fill=fill)
    t(d, (x, y), "".join(p[0] for p in name.split()[:2]).upper(), fitw(TITLE, "AN", r * .6, r * 1.7), TXT, anchor="mm")


# ------------------------------------------------------------------ chrome
def screen(label):
    img = Image.new("RGB", (W * S, H * S), BG)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([2 * S, 2 * S, (W - 2) * S, (H - 2) * S], radius=12 * S, outline="#1b1b2d", width=2 * S)
    return img, d


def brand_bar(d):
    ico_palette(d, 24, 26, ACC)
    t(d, (40, 13), "GagMusic", f(TITLE, 17), TXT)
    t(d, (40, 33), "LOCAL / CYBER NOVA", f(BODY, 10), ACC)
    d.ellipse([288 * S, 8 * S, 324 * S, 44 * S], outline="#22223a", width=2 * S)
    d.ellipse([324 * S, 8 * S, 360 * S - 8 * S, 44 * S], outline="#22223a", width=2 * S)
    t(d, (306, 26), "", f(BODY, 15), TXT, anchor="mm")
    ico_disc(d, 306, 26)
    ico_gear(d, 332, 26)
    d.line([0, 52 * S, W * S, 52 * S], fill=P)


def page_header(d, title, subtitle, icons, back=False, title_size=23, y=62):
    x = 20
    if back:
        ico_back(d, 22, y + 16)
        x = 40
    icon_right = W - 8
    icon_w = 40 * len(icons)
    avail = icon_right - icon_w - x - 8
    font = fitw(TITLE, title, title_size, avail)
    t(d, (x, y), title, font, TXT)
    used = font.getlength(title) / S
    cx = icon_right - icon_w + 20
    for draw in icons:
        draw(d, cx, y + 16)
        cx += 40
    t(d, (20, y + 30), subtitle, fitw(BODY, subtitle, 13, W - 40), TXT2)
    top = y + 52
    d.line([0, top * S, W * S, top * S], fill="#202038")
    return top


def number_row(d, y, index, title, subtitle, lead="play", avatar=None, h=62):
    d.line([20 * S, (y + h - 1) * S, W * S, (y + h - 1) * S], fill="#0e0e1c")
    t(d, (20, y + h / 2 - 8), f"{index:02d}", f(BODY, 15), TXT2)
    if avatar:
        initials(d, 62, y + h / 2, 14, avatar)
        t(d, (84, y + h / 2 - 16), title, fitw(BODY, title, 16, 200), TXT)
        t(d, (84, y + h / 2 + 2), subtitle, fitw(BODY, subtitle, 12.5, 210), TXT2)
    else:
        if lead == "play":
            ico_play(d, 66, y + h / 2, 6.5, TXT2, filled=(index == 1))
        t(d, (84, y + h / 2 - 16), title, fitw(BODY, title, 16, 240), TXT)
        t(d, (84, y + h / 2 + 2), subtitle, fitw(BODY, subtitle, 12.5, 240), TXT2)
    t(d, (W - 22, y + h / 2), "›", f(BODY, 20), TXT2, anchor="rm")


# ================================================================== 1 · Artistes, liste
img1, d = screen("1 · onglet Artistes — liste numérotée, cadre demandé")
brand_bar(d)
page_header(d, "Artistes", "412 artistes · 931 morceaux", [
    lambda dd, x, y: ico_play(dd, x, y, 7, P),
    lambda dd, x, y: ico_shuffle(dd, x, y, 7, P),
    lambda dd, x, y: ico_search(dd, x, y),
    lambda dd, x, y: ico_sort(dd, x, y),
])
rows = [("Aya Nakamura", "63 titres · 9 sorties", True), ("Burna Boy", "41 titres · 6 sorties", False),
        ("Céline Dion", "112 titres · 18 sorties", False), ("Dadju", "28 titres · 4 sorties", False),
        ("Fally Ipupa", "54 titres · 11 sorties", False), ("Gims", "77 titres · 12 sorties", False),
        ("Ninho", "35 titres · 5 sorties", False), ("Tiakola", "22 titres · 3 sorties", False)]
y = 130
for i, (name, sub, _) in enumerate(rows, 1):
    number_row(d, y, i, name, sub, avatar=name)
    y += 62
t(d, (20, y + 16), "En haut : lecture de tout l'index (931 titres) et aléatoire.", f(BODY, 11.5), ACC)
t(d, (20, y + 32), "Chaque ligne : le triangle lit cet artiste, l'appui sur la ligne ouvre sa fiche et le chevron.", f(BODY, 11.5), TXT2)

# ================================================================== 2 · Artistes, grille
img2, d = screen("2 · onglet Artistes — grille validée, même cadre")
brand_bar(d)
page_header(d, "Artistes", "412 artistes · 931 morceaux", [
    lambda dd, x, y: ico_play(dd, x, y, 7, P),
    lambda dd, x, y: ico_shuffle(dd, x, y, 7, P),
    lambda dd, x, y: ico_search(dd, x, y),
    lambda dd, x, y: ico_sort(dd, x, y),
])


def artist_card(d, x, y, name, sub, play=True):
    d.rounded_rectangle([x * S, (y + 6) * S, (x + 154) * S, (y + 196) * S], radius=8 * S, fill=SURF)
    initials(d, x + 77, y + 62, 46, name)
    t(d, (x + 12, (y + 120)), name, fitw(BODY, name, 16, 130), TXT)
    t(d, (x + 12, (y + 144)), sub, fitw(BODY, sub, 12.5, 130), TXT2)
    if play:
        d.ellipse([(x + 112) * S, (y + 156) * S, (x + 138) * S, (y + 182) * S], fill=P)
        ico_play(d, x + 125, y + 170, 5.2, BG)


y = 118
for i, (name, sub, _) in enumerate(rows[:6]):
    col, row = i % 2, i // 2
    artist_card(d, 20 + col * 166, y + row * 202, name, sub)
t(d, (20, 728), "La grille validée tient sous le même cadre :", f(BODY, 11), ACC)
t(d, (20, 744), "mêmes icônes, même sous-titre, mêmes filets.", f(BODY, 11), TXT2)

# ================================================================== 3 · Fiche artiste
img3, d = screen("3 · fiche artiste — même cadre, morceaux numérotés")
brand_bar(d)
top = page_header(d, "Aya Nakamura", "63 titres · 9 sorties · 2016—2024", [
    lambda dd, x, y: ico_play(dd, x, y, 7, P),
    lambda dd, x, y: ico_shuffle(dd, x, y, 7, P),
    lambda dd, x, y: ico_kebab(dd, x, y),
], back=True, title_size=20)
tracks = [("Djadja", "Nakamura · 2018 · 3:51"), ("Copines", "Nakamura · 2018 · 3:18"),
          ("Pookie", "Nakamura · 2018 · 3:02"), ("Oumou Sangaré", "Aya · 2020 · 3:44"),
          ("Plus jamais (feat. Stormzy)", "Aya · 2020 · 3:20"), ("Bob Marley", "Aya · 2020 · 2:57"),
          ("Jolie nana", "Aya · 2020 · 2:31"), ("Yatana", "Aya · 2020 · 3:12"),
          ("Champion", "Nakamura · 2018 · 3:40")]
y = top + 8
for i, (title, sub) in enumerate(tracks, 1):
    number_row(d, y, i, title, sub, h=60)
    y += 60

# ================================================================== planche
CAP = 150
sheet = Image.new("RGB", ((W * 3 + 60) * S, (H + CAP) * S), "#06060b")
for i, im in enumerate((img1, img2, img3)):
    sheet.paste(im, ((i * (W + 20) + 10) * S, 8 * S))
d = ImageDraw.Draw(sheet)


def cap(i, title, lines):
    # device pixels: the frames were pasted at H*S, so captions start right below them
    x, yy = (i * (W + 20) + 12) * S, H * S + 34
    d.text((x, yy), title, font=f(TITLE, 11), fill=TXT)
    yy += int(21 * S)
    for line in lines:
        d.text((x, yy), line, font=f(BODY, 10.5), fill="#9aa0c8")
        yy += int(14.5 * S)


cap(0, "1  LISTE NUMÉROTÉE", ["Exactement le cadre demandé : barre de", "marque, filet, titre + quatre icônes,", "sous-titre seul, filet, lignes 01, 02…"])
cap(1, "2  GRILLE (déjà validée)", ["Même cadre, contenu en deux colonnes :", "vos portraits ronds restent.", "Le bouton de lecture est facultatif."])
cap(2, "3  FICHE ARTISTE", ["Même cadre, retour + nom + trois icônes,", "chiffres sur leur ligne, puis les titres", "numérotés de l'artiste."])
sheet.save("/home/user/GagMusic/docs/maquettes/artistes-cadre.png")
print(sheet.size)
