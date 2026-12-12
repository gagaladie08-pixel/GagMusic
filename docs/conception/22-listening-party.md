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

## Ce qui n'est pas fait

- **Aucun son n'est transmis.** `NoNetworkPartyTransport` échoue franchement : l'écran prévient que
  personne ne peut rejoindre, au lieu de faire croire qu'une session fonctionne.
- Pas de serveur de mise en relation, pas de WebRTC, pas de capture du son d'ExoPlayer.

## Étape suivante

1. Prototyper la capture audio d'ExoPlayer vers un flux WebRTC (Opus stéréo, ~128 kbit/s).
2. Écrire un petit serveur de mise en relation (échange des offres/réponses uniquement).
3. Fournir un `PartyTransport` réel et le brancher à la place de `NoNetworkPartyTransport`.
