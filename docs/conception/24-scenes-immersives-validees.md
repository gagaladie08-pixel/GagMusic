# Scènes immersives : thèmes validés et critères

## Règles pour chaque Claude qui travaille sur un thème

1. **Avant de proposer quoi que ce soit** pour le thème à améliorer, analyse bien **chacun des thèmes validés** ci-dessous, en lisant son code et pas seulement ce résumé.
2. Aucun code sans l’accord explicite de l’utilisateur.
3. Reprends le niveau d’exigence des références, pas leurs effets : chaque thème reste dans son ADN.
4. Seul l’utilisateur valide un thème. Quand il le valide clairement, ajoute-le ici (ADN et ce qui a marché).
5. Note aussi en une ligne ce qu’il refuse, pour éviter à un autre Claude de le reproposer.
6. Actualise la branche `arena/player-puzzle-immersif` avant de lire ce fichier et avant de l’écrire. Reste bref.

## Critères communs

- Une idée forte par thème, reconnaissable en deux secondes.
- Une scène qui évolue au fil de la chanson : pas de couplets monotones.
- Pochette, titre et paroles intégrés au décor, pas simplement posés par-dessus.
- Matières crédibles et lisibles (scotch, papier, lumière).
- Mouvements calés sur le rythme ou les phrases.

## Thèmes validés

Le code est dans `app/src/main/java/com/gagmusic/app/ui/components/`.

| Thème | Fichier | ADN et ce qui marche |
|---|---|---|
| Neon Disco | `DiscoScene.kt` | Tout part de la boule à facettes ; la caméra y plonge avant le refrain ; tunnel de la pochette ; couleurs tirées de la pochette |
| Cyber Nova | `CyberScene.kt` | La pochette est une IA qui s’éveille ; transitions au laser ; drone sur sol mouillé, mosaïque, supernova qui reconstruit puis désintègre la pochette ; ville habillée de ses morceaux |
| Slay Queen | `QueenScene.kt` | Miroirs et bijoux en couplet, ruche et défilé en refrain, couronnement dans les silences ; or liquide entre les mondes |
| Rainbow Pop | `RainbowScene.kt` | Planète bonbon en couplet, diamant-puzzle en refrain, un seul vol continu entre les deux ; planète manipulable au doigt |
| Survivor | `SurvivorScene.kt` | La pochette déchirée se recolle au fil des couplets et se déplie en affiche ; rien ne coupe, tout bouge à la main |
| Pop Revolution | `PopScene.kt` | Monde 1989 et monde BABYMONSTER en alternance : polaroïds, toit, scène, arène, jukebox ; écriture au marqueur |
| Villain Era | `VillainScene.kt` | « La revanche en une » : la presse l’attaque, elle reprend sa une ; couplets en trois lieux (mur scotché, chambre noire, kiosque) ; titre barré puis réécrit au rouge à lèvres ; le feu ouvre les refrains ; mur de unes au final, baiser en outro |
| Velvet Stage | `VelvetScene.kt` | « Le soir de la première » : un projecteur suit la pochette ; loge au miroir, coulisses, enseigne à paillettes, lune et poussière d’étoiles, fosse, hall-pochette, chevalet, bougie ; changements par la machinerie du théâtre ; public au final, lampe à éteindre |
| Pink Y2K | `PinkScene.kt`, `PinkPlan.kt`, `PinkExtras.kt` | « Allô, bubblegum » : un message devient jeton, boule de gomme, CD puis « Bisous » ; clapet à breloques, machine à chewing-gums, baladeur CD ; trois refrains différents ; bulles à éclater pendant les silences ; rythme calé sur les battements |
| Bad Angel | `SignatureScenes.kt`, `AngelArt.kt`, `AngelFinale.kt` | Cathédrale sous l’orage : portes, confessionnal, nef aux cierges ; la fissure ouvre l’écran avant le refrain ; pochette sur la toile du parapluie au refrain |
| Pink Venom | `VenomScene.kt`, `VenomPlan.kt`, `VenomLyrics.kt`, `VenomArt.kt` | « La contamination » : la pochette est une affiche collée dans un mur, mordue puis recolorée par le venin ; morsure avant le refrain ; venin qui remplit l’écran au rythme du premier refrain ; mosaïque dans les écailles ; tunnel de veines au pont ; une écriture animée par partie (collage, griffe, venin, écailles, veines) ; affiches déchirées, brossées ou effondrées entre les parties |

## Refus notés

- Villain Era : le serpent animé sur le téléphone n’a pas convaincu ; il a été remplacé par le mur qui se fissure.
- Pink Y2K : polices et animations d’écriture génériques, transitions faibles, tremblement des lettres T9.
- Bad Angel : les ailes, au rendu non réussi.
- Solara : les chaînes du refrain et la loupe qui cachait les mots.
- Pink Venom : pochette posée comme un autocollant (cadre blanc et ombre) ; paroles coupées sur les lignes longues.
