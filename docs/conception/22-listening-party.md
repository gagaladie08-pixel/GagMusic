# 22 — Listening Party

## Principe

Une session réunit au plus **5 personnes** autour d'un code de 5 caractères.
L'hôte est le seul à posséder la musique : les invités reçoivent le son en direct,
sans aucun fichier. Quand l'hôte quitte, la session se termine.

## Ce qui est fait

- Écran de l'onglet : créer une session, afficher et copier le code, rejoindre avec un code,
  liste des participants, quitter ou terminer.
- Règles de session testées sur JVM (`PartyRules`) : code sans caractères ambigus (ni I, L, O, 0, 1),
  limite de 5 personnes, pas de doublon, nom nettoyé.
- Un `PartyTransport` abstrait la liaison entre téléphones.

- **Capture du son (prototype).** `AudioTapProcessor` copie le son décodé d'ExoPlayer sans le modifier
  (avant le volume système) et sans micro : le manifeste reste sans `RECORD_AUDIO`. La carte
  « Son capté sur ce téléphone » affiche le format, le débit et un niveau, pour vérifier la capture
  sur un vrai téléphone avant de construire le réseau. Seul le PCM 16 bits est capté ; un morceau en
  haute résolution joue normalement mais est signalé comme non capté.

## Décision à prendre : comment le son voyage

- **WebRTC audio** (premier plan) : la bibliothèque Android prend le son à injecter par le chemin du
  micro (`AudioRecord`). Cela demande la permission `RECORD_AUDIO`, que le projet s'interdit
  (`verify-project.py` la refuse). À éviter sans décision explicite.
- **Son compressé par un relais** (WebSocket) : l'hôte encode le son capté (AAC), le serveur le
  retransmet, les invités le lisent avec ExoPlayer. Pas de micro, pas de NAT/TURN, fonctionne en 4G ;
  décalage de quelques secondes.
- **WebRTC en canal de données** : sans micro mais il faut encoder soi-même et gérer NAT/TURN.

## Ce qui n'est pas fait

- **Aucun son n'est transmis.** `NoNetworkPartyTransport` échoue franchement : l'écran prévient que
  personne ne peut rejoindre, au lieu de faire croire qu'une session fonctionne.
- Pas de serveur, pas d'encodage, pas d'envoi : la capture est seulement mesurée.

## Étape suivante

1. Vérifier sur un téléphone que la carte « Son capté » affiche un débit pendant la lecture.
2. Choisir le mode de transport (voir ci-dessus).
3. Fournir un `PartyTransport` réel et le brancher à la place de `NoNetworkPartyTransport`.
