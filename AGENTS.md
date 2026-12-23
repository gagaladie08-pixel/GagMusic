# Consignes pour qui code sur GagMusic

## Mode immersif (thèmes actuels et à venir)

- Le titre défile quand il est trop long, il n’est jamais coupé : `Modifier.titleMarquee().testTag("immersive_title")`, sans `TextOverflow.Ellipsis`. `scripts/verify-project.py` refuse un titre immersif sans défilement.
