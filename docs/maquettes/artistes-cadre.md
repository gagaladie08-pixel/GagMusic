# Artistes dans le cadre demandé

![Les trois écrans](artistes-cadre.png)

Rien n'est modifié dans l'application : ce sont des dessins à l'échelle (360 × 800 dp,
palette Cyber Nova, Orbitron/Rajdhani, tailles de texte du thème).

Le cadre repris à la lettre :

```
GagMusic · LOCAL / CYBER NOVA           ◉   ⚙
────────────────────────────────────────────────
Artistes                    ▶  ⤨  ⌕  ≡
412 artistes · 931 morceaux
────────────────────────────────────────────────
01   Aya Nakamura      ·  63 titres · 9 sorties   ›
02   Burna Boy         ·  41 titres · 6 sorties   ›
```

## Écran 1 — l'index en liste numérotée

- Barre de marque inchangée, filet sous elle.
- **Une seule ligne d'icônes**, collée à droite, juste à côté du titre, comme votre schéma :
  lecture, aléatoire, recherche, tri.
- **Le sous-titre sur sa propre ligne**, sous le titre, et non à côté des icônes.
- Filet, puis les artistes numérotés **01, 02, 03…** avec pastille d'initiales, nom, chiffres
  et chevron. L'appui ouvre la fiche ; le triangle lit l'artiste sur place.
- Les deux icônes de lecture agissent sur **tout l'index** (931 morceaux), pas sur un seul
  artiste : c'est le seul sens possible pour un bouton placé dans l'en-tête.

## Écran 2 — la même chose en grille

Vous aviez validé une grille à deux colonnes avec portraits ronds. Elle tient sous le même
cadre : mêmes icônes, même sous-titre, mêmes filets, mêmes numéros. C'est le compromis que je
propose si vous voulez garder vos portraits ronds — sinon l'écran 1 est strictement votre
schéma.

## Écran 3 — la fiche artiste

- Même cadre : retour, nom de l'artiste, filet, chiffres sur leur ligne, filet.
- Trois icônes au lieu de quatre (lecture, aléatoire, menu) : le nom d'un artiste est plus
  long que « Artistes », quatre icônes le rogneraient. Mesuré : sur 360 dp, avec quatre icônes
  à 40 dp il reste 156 dp, et « Bibliothèque » en demande 155 à 23 dp. Ça passe à un dp près,
  un nom d'artiste plus long ne passe pas.
- Les morceaux de l'artiste suivent la même numérotation, mêmes filets.

## Deux points à trancher

1. **Liste (écran 1) ou grille (écran 2)** pour l'index ? Votre schéma montre une liste, mais
   la grille était votre choix de départ ; je peux faire les deux avec un réglage.
2. Sur la fiche, je garde les sections Albums / Singles / Participations **sous** la liste
   numérotée, ou je les remplace par elle ?
