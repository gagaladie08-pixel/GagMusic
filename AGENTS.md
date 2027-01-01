# Consignes pour qui code sur GagMusic

## Mode immersif (thèmes actuels et à venir)

- Le titre défile quand il est trop long, il n’est jamais coupé : `Modifier.titleMarquee().testTag("immersive_title")`, sans `TextOverflow.Ellipsis`. `scripts/verify-project.py` refuse un titre immersif sans défilement.

Avant de proposer ou de coder quoi que ce soit sur un thème, lis `docs/conception/24-scenes-immersives-validees.md` et suis ses règles.

Cyber Nova « l’Éveil » (`CyberScene.kt`, `CyberPlan.kt`) est **validé** (26/12/2026) : ne le modifie pas sans demande.

Bad Angel (`AngelArt.kt`, `AngelFinale.kt`, scène dans `SignatureScenes.kt`, images `angel_*`) est **validé** (26/12/2026) : ne le modifie pas sans demande. Pas d’ailes ; le refrain garde l’ancien parapluie avec la pochette sur la toile.
