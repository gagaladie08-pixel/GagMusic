# Reprise rapide (à lire au début d'une nouvelle conversation)

- Branche de travail : `playlist-premium` (`main` + `bibliotheque-lignes-index`, fusionnés le 28/12 ; l’ancienne branche est supprimée). Ne pas toucher à `main` sans accord.
- Compilation et tests : lancer le workflow `gagmusic-apk.yml` sur la branche.
- Fait : bibliothèque, file d'attente, navigation mémorisée, menu du lecteur à tuiles, synchro, recherche de paroles, petite fenêtre.
- Reste : écran « Traduire les paroles » ; tester sur le téléphone.
- Égaliseur codé (voir `docs/EGALISEUR_EFFETS.md`) ; restent à développer : effets sonores, « Sec » et « Largeur ».
- Toujours demander un token neuf, limité à ce dépôt ; ne jamais l'écrire dans un fichier.
- Prévenir le propriétaire quand une discussion devient longue et consomme beaucoup, et l’aider à en ouvrir une nouvelle (message de reprise prêt à copier). Il écrit en français.
- Codée, à tester sur téléphone : page de playlist (voir `docs/maquettes/gag_playlist_*.png`). En haut : pochettes fondues de façon artistique
  jusqu'aux bords (teinte du thème, pas de collage), un seul compteur, « Renouvelée dans N jours », grands boutons
  Lecture et Aléatoire, « Garder une copie », titres sans album ni année. En défilant : en-tête réduit avec nom et lecture.
