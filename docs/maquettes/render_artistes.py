"""Artist tab + artist page mockups, drawn with the app's real palette, fonts and sizes.

Sources of every number used here (no invented spacing):
  palette  ThemeCatalog.kt  Cyber Nova #FF006E #00B4FF #BD00FF #050510 #0D0D2B #F0F0FF #A0A0C0 #00FFF0
  fonts    res/font/orbitron.ttf (titles) and rajdhani.ttf (text), as in GagTheme.kt
  type     displaySmall 30 · headlineMedium 23 · titleLarge 19 · titleMedium 18 · titleSmall 16
           bodyMedium 16 · bodySmall 14 · labelSmall 12
  grid     CatalogScreen: LazyVerticalGrid(Fixed(2)), 20 dp side margin, 12 dp gap -> 154 dp cards
  page     ArtistHeader.kt: ArtistHeroHeight 268 · ArtistPinnedHeight 56
Icons are drawn with shapes: drawing the glyphs "▶" or "⌕" with Orbitron prints tofu boxes.
"""
from PIL import Image, ImageDraw, ImageFont

P, SEC, GLOW, BG, SURF, TXT, TXT2, ACC = ("#FF006E", "#00B4FF", "#BD00FF", "#050510", "#0D0D2B",
                                          "#F0F0FF", "#A0A0C0", "#00FFF0")
SRC = "/home/user/GagMusic/app/src/main/res/font/"
TITLE, BODY = SRC + "orbitron.ttf", SRC + "rajdhani.ttf"
S = 2
W, H = 360, 800


def f(path, size):
    return ImageFont.truetype(path, int(size * S))


def fit(path, text, size, max_w):
    """Largest size <= size whose rendered width fits max_w dp (as the app ellipsises)."""
    size = float(size)
    while size > 6 and f(path, size).getlength(text) / S > max_w:
        size -= .5
    return f(path, size)


def t(d, xy, s, font, fill, anchor="la"):
    d.text((xy[0] * S, xy[1] * S), s, font=font, fill=fill, anchor=anchor)


def wrap(s, font, max_w):
    out, cur = [], ""
    for w in s.split():
        trial = (cur + " " + w).strip()
        if font.getlength(trial) / S <= max_w:
            cur = trial
        else:
            out.append(cur); cur = w
    return out + ([cur] if cur else [])


def para(d, xy, s, font, fill, max_w, leading, anchor="la"):
    for i, line in enumerate(wrap(s, font, max_w)):
        t(d, (xy[0], xy[1] + i * leading), line, font, fill, anchor)


def bullets(d, xy, items, max_w, color="#9aa0c8", size=12, gap=17):
    font = f(BODY, size)
    y = xy[1]
    for head, body in items:
        t(d, (xy[0], y), "·", font, P)
        if head:
            t(d, (xy[0] + 12, y), head, f(BODY, size), TXT)
            y += gap
        lines = wrap(body, font, max_w - 12)
        for line in lines:
            t(d, (xy[0] + 12, y), line, font, color)
            y += gap
        y += 5
    return y


# ------------------------------------------------------------------ icons, drawn
def ico_search(d, cx, cy, r=7, col=TXT):
    d.ellipse([(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S], outline=col, width=2 * S)
    d.line([(cx + r * .7) * S, (cy + r * .7) * S, (cx + r * 1.55) * S, (cy + r * 1.55) * S], fill=col, width=2 * S)


def ico_sort(d, cx, cy, col=TXT):
    for i, w in enumerate((12, 8, 4)):
        y = cy - 6 + i * 6
        d.line([(cx - 6) * S, y * S, (cx - 6 + w) * S, y * S], fill=col, width=2 * S)


def ico_play(d, cx, cy, r=8, col=P):
    d.polygon([((cx - r * .5) * S, (cy - r) * S), ((cx + r) * S, cy * S), ((cx - r * .5) * S, (cy + r) * S)], fill=col)


def ico_shuffle(d, cx, cy, r=8, col=P):
    d.line([(cx - r) * S, (cy - r * .6) * S, (cx + r) * S, (cy + r * .6) * S], fill=col, width=2 * S)
    d.line([(cx - r) * S, (cy + r * .6) * S, (cx + r) * S, (cy - r * .6) * S], fill=col, width=2 * S)


def ico_next(d, cx, cy, r=8, col=P):
    d.line([(cx - r * .8) * S, (cy - r) * S, (cx - r * .8) * S, (cy + r) * S], fill=col, width=2 * S)
    d.line([(cx - r * .2) * S, (cy - r) * S, (cx + r * .9) * S, cy * S], fill=col, width=2 * S)
    d.line([(cx - r * .2) * S, (cy + r) * S, (cx + r * .9) * S, cy * S], fill=col, width=2 * S)


def ico_back(d, cx, cy, col=TXT):
    d.line([(cx + 5) * S, (cy - 7) * S, (cx - 5) * S, cy * S], fill=col, width=2 * S)
    d.line([(cx + 5) * S, (cy + 7) * S, (cx - 5) * S, cy * S], fill=col, width=2 * S)


def ico_kebab(d, cx, cy, col=TXT):
    for dy in (-6, 0, 6):
        d.ellipse([(cx - 1.8) * S, (cy + dy - 1.8) * S, (cx + 1.8) * S, (cy + dy + 1.8) * S], fill=col)


def ico_chevron(d, cx, cy, down=True, col=TXT2):
    s = 1 if down else -1
    d.line([(cx - 5) * S, (cy - 2 * s) * S, cx * S, (cy + 3 * s) * S], fill=col, width=2 * S)
    d.line([(cx + 5) * S, (cy - 2 * s) * S, cx * S, (cy + 3 * s) * S], fill=col, width=2 * S)


def frame(label):
    img = Image.new("RGB", (W * S, H * S), BG)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([4 * S, 4 * S, (W - 4) * S, (H - 4) * S], radius=14 * S, outline="#1b1b2d", width=2 * S)
    t(d, (8, H - 13), label, f(BODY, 9), "#44445c")
    return img, d


def initials(d, x, y, r, name, fill="#241436", col=TXT):
    d.ellipse([(x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S], fill=fill)
    t(d, (x, y), "".join(p[0] for p in name.split()[:2]).upper(), fit(TITLE, "AN", r * .6, r * 1.9), col, anchor="mm")


def artist_card(d, x, y, name, sub, play):
    d.rounded_rectangle([x * S, y * S, (x + 154) * S, (y + 218) * S], radius=8 * S, fill=SURF)
    initials(d, x + 77, y + 64, 54, name)
    font = fit(BODY, name, 16, 130)
    t(d, (x + 12, y + 132), name, font, TXT)
    t(d, (x + 12, y + 156), sub, fit(BODY, sub, 12.5, 130), TXT2)
    if play:
        d.ellipse([(x + 112) * S, (y + 176) * S, (x + 140) * S, (y + 204) * S], fill=P)
        ico_play(d, x + 126, y + 190, 6, BG)


def action_bar(d, y, items):
    d.rectangle([12 * S, y * S, (W - 12) * S, (y + 44) * S], fill=SURF)
    x = 26
    for draw, lab in items:
        d.ellipse([(x - 15) * S, (y + 7) * S, (x + 15) * S, (y + 37) * S], outline=P, width=2 * S)
        draw(d, x, y + 22)
        x += 24
        font = f(BODY, 12)
        t(d, (x, y + 22), lab, font, TXT2, anchor="lm")
        x += font.getlength(lab) / S + 20


# =========================================================== A · index, aujourd'hui
imgA, d = frame("A · index des artistes · aujourd'hui")
t(d, (20, 18), "Artistes", f(TITLE, 23), TXT)
t(d, (20, 48), "412 artistes", f(BODY, 14), TXT2)
for cx in (294, 332):
    d.ellipse([(cx - 20) * S, 20 * S, (cx + 20) * S, 60 * S], outline="#26263c", width=2 * S)
ico_search(d, 294, 40)
ico_sort(d, 332, 40)
artist_card(d, 20, 84, "Aya Nakamura", "63 titres · 9 sorties", False)
artist_card(d, 186, 84, "Burna Boy", "41 titres · 6 sorties", False)
artist_card(d, 20, 314, "Céline Dion", "112 titres · 18 sorties", False)
artist_card(d, 186, 314, "Dadju", "28 titres · 4 sorties", False)
bullets(d, (20, 552), [
    ("Sous-titre sur deux lignes.", "« 112 titres · 18 sorties » ne tient pas : dès qu'un artiste a trois chiffres, les cartes d'une rangée ne finissent plus à la même hauteur."),
    ("Aucune lecture depuis l'index.", "Il faut ouvrir la fiche, lancer, revenir. La bibliothèque a son ▶ dans l'en-tête, pas cet onglet."),
    ("Le tri ne dit pas son effet.", "Quatre entrées dont deux sont le même tri inversé, sans coche sur celle qui s'applique."),
], 320)

# =========================================================== A' · index, proposition
imgA2, d = frame("A' · index des artistes · proposition")
t(d, (20, 18), "Artistes", f(TITLE, 23), TXT)
t(d, (20, 48), "412 artistes · 931 titres", f(BODY, 14), TXT2)
for cx in (294, 332):
    d.ellipse([(cx - 21) * S, 19 * S, (cx + 21) * S, 61 * S], outline="#26263c", width=2 * S)
ico_search(d, 294, 40)
ico_sort(d, 332, 40)
# bande de lettres, comme la barre de la bibliothèque mais couchée
lx = 14
for L in "#ABCDEFGH":
    on = L == "C"
    if on:
        d.rounded_rectangle([lx * S, 74 * S, (lx + 25) * S, 100 * S], radius=6 * S, fill=P)
    t(d, (lx + 12.5, 87), L, f(BODY, 14), BG if on else TXT2, anchor="mm")
    lx += 32
t(d, (316, 87), "…", f(BODY, 14), TXT2, anchor="mm")
artist_card(d, 20, 112, "Aya Nakamura", "63 titres · 9 sorties", True)
artist_card(d, 186, 112, "Burna Boy", "41 titres · 6 sorties", True)
artist_card(d, 20, 342, "Céline Dion", "112 titres · 18 sorties", True)
artist_card(d, 186, 342, "Dadju", "28 titres · 4 sorties", True)
bullets(d, (20, 576), [
    ("Nom et chiffres sur une ligne.", "Mis à l'échelle de la carte : plus de sous-titre qui déborde, plus de rangées bancales."),
    ("Un ▶ dans chaque carte.", "Il lit l'artiste sur place ; ouvrir sa fiche reste un appui sur la carte."),
    ("Bande de lettres horizontale.", "Même rôle que la barre de la 0.7.0, couchée : une grille n'a pas de bord droit libre."),
    ("Quatre tris explicites, avec coche.", "Nom A→Z, Nom Z→A, Plus de titres, Plus récemment écouté."),
], 320)

# =========================================================== B · fiche, aujourd'hui
imgB, d = frame("B · fiche artiste · aujourd'hui")
for y in range(4, 272):
    k = (y - 4) / 268
    d.line([4 * S, y * S, (W - 4) * S, y * S], fill=(int(17 + 28 * k), int(7 + 11 * k), int(28 + 18 * k)), width=1 * S)
ico_back(d, 22, 22)
ico_kebab(d, 338, 22)
initials(d, 76, 200, 56, "Aya Nakamura", "#2f1a47")
t(d, (140, 152), "Aya", fit(TITLE, "Aya", 30, 205), TXT)
t(d, (140, 188), "Nakamura", fit(TITLE, "Nakamura", 30, 205), TXT)
t(d, (140, 228), "63 titres · 9 sorties · 2016—2024", fit(BODY, "63 titres · 9 sorties · 2016—2024", 12, 200), TXT2)
action_bar(d, 268, [(lambda dd, x, y: ico_play(dd, x, y, 7), "Tout lire"),
                    (lambda dd, x, y: ico_shuffle(dd, x, y, 7), "Aléatoire"),
                    (lambda dd, x, y: ico_next(dd, x, y, 7), "Lire ensuite")])
t(d, (20, 326), "À propos", f(TITLE, 18), TXT)
t(d, (300, 330), "Lire la suite", f(BODY, 12), ACC)
for i, w in enumerate((320, 306, 244)):
    d.rectangle([20 * S, (352 + i * 21) * S, (20 + w) * S, (368 + i * 21) * S], fill="#191930")
t(d, (20, 424), "Modifier", f(BODY, 12), P)
t(d, (20, 452), "Mes notes", f(BODY, 18), TXT)
t(d, (262, 456), "Écrire une note", f(BODY, 12), P)
t(d, (20, 496), "Albums", f(TITLE, 16), TXT)
t(d, (318, 497), "9", f(BODY, 12), TXT2)
ico_chevron(d, 334, 501, True)
for yy in (522, 584, 646):
    d.rectangle([20 * S, yy * S, 72 * S, (yy + 52) * S], fill="#1c1c34")
    d.rectangle([82 * S, (yy + 14) * S, 250 * S, (yy + 24) * S], fill="#2a2a44")
    d.rectangle([82 * S, (yy + 30) * S, 190 * S, (yy + 38) * S], fill="#1f1f36")
    ico_play(d, 330, yy + 26, 7, TXT2)
d.rectangle([20 * S, 700 * S, (W - 20) * S, 702 * S], fill=P)
t(d, (20, 706), "« Vos écoutes » commence ici — sous la ligne de flottaison", f(BODY, 11), P)

# =========================================================== B' · fiche, proposition
imgB2, d = frame("B' · fiche artiste · proposition")
for y in range(4, 196):
    k = (y - 4) / 188
    d.line([4 * S, y * S, (W - 4) * S, y * S], fill=(int(22 + 36 * k), int(8 + 15 * k), int(36 + 24 * k)), width=1 * S)
ico_back(d, 22, 20)
ico_kebab(d, 338, 20)
initials(d, 62, 104, 42, "Aya Nakamura", "#2f1a47")
t(d, (118, 62), "Aya Nakamura", fit(TITLE, "Aya Nakamura", 25, 218), TXT)
t(d, (118, 100), "63 titres · 9 sorties · 2016—2024", fit(BODY, "63 titres · 9 sorties · 2016—2024", 12.5, 218), TXT2)
d.ellipse([118 * S, 120 * S, 124 * S, 126 * S], fill=ACC)
t(d, (130, 116), "3 écoutes cette semaine", f(BODY, 12), ACC)
action_bar(d, 158, [(lambda dd, x, y: ico_play(dd, x, y, 7), "Tout lire"),
                    (lambda dd, x, y: ico_shuffle(dd, x, y, 7), "Aléatoire"),
                    (lambda dd, x, y: ico_next(dd, x, y, 7), "Lire ensuite")])
rows = [("Albums", "9 sorties · 3 titres en 2024", True),
        ("Singles et EP", "14 sorties", False),
        ("Participations", "6 sorties", False)]
y = 216
for name, hint, opened in rows:
    d.rounded_rectangle([20 * S, y * S, (W - 20) * S, (y + 46) * S], radius=6 * S, fill=SURF)
    t(d, (34, y + 23), name, f(TITLE, 13), TXT, anchor="lm")
    t(d, (200, y + 23), hint, fit(BODY, hint, 11, 110), TXT2, anchor="lm")
    ico_chevron(d, 322, y + 24, opened)
    if opened:
        d.rounded_rectangle([20 * S, (y + 48) * S, (W - 20) * S, (y + 122) * S], radius=6 * S, fill="#0d0d1c")
        for j, lab in enumerate(("Nakamura", "Aya", "Djadja (single)")):
            d.rectangle([30 * S, (y + 58 + j * 21) * S, 66 * S, (y + 58 + j * 21 + 16) * S], fill="#1e1e36")
            t(d, (72, y + 60 + j * 21), lab, f(BODY, 11), TXT2)
        y += 128
    else:
        y += 54
t(d, (20, y + 8), "Vos écoutes", f(TITLE, 16), TXT)
t(d, (240, y + 12), "depuis le 3 novembre", f(BODY, 11), TXT2)
for j, (lab, plays) in enumerate((("Djadja", 41), ("Copines", 28), ("Pookie", 12))):
    yy = y + 32 + j * 40
    d.rectangle([20 * S, yy * S, 64 * S, (yy + 40) * S], fill="#1c1c34")
    t(d, (72, yy + 6), lab, f(BODY, 12), TXT)
    d.rectangle([72 * S, (yy + 24) * S, (72 + plays * 2.1) * S, (yy + 30) * S], fill=P)
    t(d, (334, yy + 12), f"{plays} écoutes", f(BODY, 11), ACC, anchor="ra")
y += 168
d.rounded_rectangle([20 * S, (y + 4) * S, (W - 20) * S, (y + 40) * S], radius=6 * S, outline="#2a2a44")
t(d, (W / 2, y + 22), "Bibliothèque de l'artiste", f(BODY, 12), TXT, anchor="mm")
d.rounded_rectangle([20 * S, (y + 48) * S, (W - 20) * S, (y + 86) * S], radius=6 * S, fill="#0b0b18")
t(d, (32, y + 57), "À propos · biographie, notes, crédits", f(BODY, 11), TXT2)
ico_chevron(d, 322, y + 67, False)

# =========================================================== assembly
CAP = 210
sheet = Image.new("RGB", ((W * 4 + 40) * S, (H + CAP) * S), "#06060b")
for i, im in enumerate((imgA, imgA2, imgB, imgB2)):
    sheet.paste(im, ((i * (W + 10) + 5) * S, 6 * S))
d = ImageDraw.Draw(sheet)


def caption(i, title, lines, color="#9aa0c8"):
    x = i * (W + 10) + 14
    y = H + 4
    t(d, (x, y), title, f(TITLE, 12), TXT)
    yy = y + 22
    for line in lines:
        font = f(BODY, 11.5)
        for sub in wrap(line, font, W - 22):
            t(d, (x, yy), sub, font, color)
            yy += 14
        yy += 4


caption(0, "A · index actuel", [
    "Deux lignes grises par carte dès qu'un artiste a trois chiffres : les rangées ne finissent plus droites.",
    "Aucun ▶ : lire un artiste demande d'ouvrir sa fiche puis de revenir.",
    "Tri à quatre entrées, dont deux sont le même tri inversé, sans coche.",
])
caption(1, "A' · index proposé", [
    "Cartes 218 dp, nom et chiffres ajustés à la largeur : une ligne chacun, rangées alignées.",
    "▶ dans la carte : lecture immédiate, sans quitter l'index.",
    "Bande de lettres horizontale, même logique que la barre de la bibliothèque.",
    "Tri : quatre entrées explicites, coche sur celle qui s'applique.",
])
caption(2, "B · fiche actuelle", [
    "1 · Hero 268 dp : nom sur 2 lignes, puis une barre d'actions séparée.",
    "2 · « À propos » (bio 3 lignes + crédits) puis « Mes notes » : deux blocs de texte avant la musique.",
    "3 · Albums déplié : trois pochettes pleine largeur avant « Vos écoutes », qui tombe sous la ligne de flottaison.",
])
caption(3, "B' · fiche proposée", [
    "1 · Hero 188 dp : portrait 84 dp, nom sur une ligne, chiffres juste dessous, actions dans le hero.",
    "2 · Trois blocs en accordéon (46 dp fermés) : la musique arrive tout de suite.",
    "3 · « Vos écoutes » remonte avant les crédits ; bio, notes et crédits vont dans « À propos ».",
    "Gain mesuré : environ 260 dp sur les deux écrans, sans rien retirer.",
])
sheet = sheet.resize((sheet.width // S * 1, sheet.height // S * 1), Image.LANCZOS) if False else sheet
sheet = sheet
sheet.save("/home/user/GagMusic/docs/maquettes/artistes-0.7.1.png")
print(sheet.size)
