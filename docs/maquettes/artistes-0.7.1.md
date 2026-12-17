# Artistes — dessin proposé (0.7.1)

![Les quatre écrans](artistes-0.7.1.png)

Dessin seul : **aucun fichier de l'application n'a été modifié**. Les mesures et les couleurs
sont celles du code actuel (palette Cyber Nova, Orbitron/Rajdhani, grille 2 colonnes
`20 + 12 + 154`, hero 268 dp) pour que la maquette dise la vérité sur la place disponible.

## Onglet Artistes — ce qui coince aujourd'hui

1. **Le sous-titre passe à deux lignes** dès qu'un artiste dépasse 99 titres
   (« 112 titres · 18 sorties »), donc les cartes d'une même rangée ne finissent plus à la
   même hauteur. Visible sur `Céline Dion` dans le dessin A.
2. **Aucune lecture depuis l'index.** La bibliothèque a son ▶ dans l'en-tête ; ici il faut
   ouvrir la fiche, lancer, revenir. C'est l'action la plus fréquente des deux écrans.
3. **Le tri ne dit pas son effet** : quatre entrées, dont deux sont le même tri inversé, et
   rien n'indique celle qui s'applique.

## Onglet Artistes — proposition (dessin A')

- Cartes de **218 dp** (au lieu de ~232) : nom et chiffres ajustés à la largeur de la carte,
  une ligne chacun, rangées alignées.
- **▶ dans la carte** : lit l'artiste sur place. Ouvrir la fiche reste un appui sur la carte —
  c'est déjà le comportement actuel, il ne change pas.
- **Bande de lettres horizontale** sous le titre : même rôle que la barre verticale de la
  bibliothèque, mais couchée, parce qu'une grille à deux colonnes n'a pas de bord droit libre.
- **Tri en quatre lignes explicites** avec une coche sur l'active, et le nom du tri affiché
  sous le titre : « Nom A→Z · Nom Z→A · Plus de titres · Plus récemment écouté ».
  Le tri « Plus récemment écouté » est le seul critère vraiment neuf ; il n'utilise que
  l'historique déjà stocké.

## Fiche artiste — ce qui coince aujourd'hui

Sur un écran de 730 dp utiles, dans l'ordre actuel :

| bloc | hauteur |
|---|---|
| hero (portrait 112, nom 2 lignes, chiffres) | 268 dp |
| barre d'actions séparée | 44 dp |
| « À propos » (3 lignes de bio + source + boutons) | ~150 dp |
| « Mes notes » | ~42 dp |
| en-tête « Albums » + 3 pochettes pleine largeur | ~230 dp |

La première sortie commence vers **590 dp** et « Vos écoutes » — la seule chose que cette
application fait et que les autres ne font pas — tombe **sous la ligne de flottaison**. On
ouvre sur le portrait et du texte, pas sur la musique de l'artiste.

## Fiche artiste — proposition (dessin B')

1. **Hero 188 dp** au lieu de 268 : portrait 84 dp à gauche, nom sur une ligne (réduit à la
   largeur disponible, jamais coupé), chiffres dessous, et une ligne d'activité
   (« ● 3 écoutes cette semaine ») qui n'existe nulle part aujourd'hui.
2. **Les actions entrent dans le hero** : plus de bande séparée à 44 dp, tout en haut de la
   page, là où le pouce arrive sans effort.
3. **Les trois blocs deviennent un accordéon de trois lignes** (46 dp fermés) : on ne voit
   plus douze pochettes avant la musique. Le bloc ouvert garde ses pochettes, en rangée
   horizontale plutôt qu'en pile.
4. **« Vos écoutes » remonte** avant les crédits, avec le nombre d'écoutes réel par titre.
5. **Biographie, notes et crédits réunis dans un « À propos » replié** en bas de page.

Gain mesuré : **environ 260 dp** sur les deux écrans, sans retirer une seule fonction.

## Ce que je vous demande de trancher

- **A** ▶ dans la carte d'artiste : oui ou non ?
- **B** bande de lettres horizontale sur l'index : utile, ou du décor sur 412 artistes ?
- **C** tri « Plus récemment écouté » : je le code, ou je m'en tiens aux tris existants ?
- **D** fiche : accordéon (une seule section ouverte à la fois) ou trois sections indépendantes ?
- **E** biographie repliée par défaut dans « À propos », ou visible sur trois lignes comme
  aujourd'hui ? (Vous aviez demandé trois lignes + « Voir plus » à l'époque.)
- **F** hero à 188 dp : assez court, ou je descends à 160 avec le portrait à 72 ?

## Ce que le dessin ne touche pas

Les couleurs, les polices, les textes, la carte de partage et la fusion d'artistes depuis la
page (annoncées pour plus tard). Rien de ce qui est montré ici n'est encore dans
l'application : la 0.7.0 livrée reste la référence tant que vous n'avez pas dit oui.
