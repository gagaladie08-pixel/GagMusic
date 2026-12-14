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

## Choix du transport : un relais, son AAC

Décidé : l'hôte envoie le son une seule fois à un **relais** (WebSocket), qui le redistribue aux invités.
Pas de micro (le projet l'interdit), pas de NAT ni de TURN, fonctionne entre pays et en 4G.
WebRTC a été écarté : la bibliothèque Android injecte le son par le chemin du micro.

- **Hôte** : `AacEncoder` (AAC-LC 256 kbit/s, ADTS) -> `FrameBatcher` (paquets de 100 ms) -> relais.
- **Relais** (`server/`) : ajoute l'heure du serveur et un numéro de trame, puis copie aux invités.
  Il ne décode ni ne garde rien. Un invité trop lent saute des trames sans ralentir les autres.
- **Invité** : `GuestPlayer` décode (MediaCodec) et joue (AudioTrack) chaque trame 4 s après son arrivée
  au relais, sur l'horloge du relais (`ClockSync`, mesurée par pings). Un invité qui arrive plus tard
  applique la même règle : tous tombent sur le même instant.
- **Adresse du serveur** : saisie dans l'onglet (« Serveur »), enregistrée sur le téléphone, toujours
  en `wss://` (les adresses non chiffrées sont refusées).

## Ce qui est testé, et ce qui ne l'est pas

Testé automatiquement : règles de session, protocole, horloge, adresse, en-têtes ADTS, regroupement
des trames, serveur (13 tests). **Pas encore éprouvé sur un téléphone** : l'encodage et la lecture
réels, la synchronisation entre invités, le comportement avec l'écran éteint.

## Limites connues

- Un invité doit garder l'application ouverte : la lecture n'est pas encore dans un service de premier plan.
- La synchronisation est au mieux de quelques dizaines de ms, plus le retard propre à chaque téléphone.
- Offre gratuite de Render : le service s'endort après 15 min sans trafic (réveil d'environ 1 min), et
  le trafic sortant du mois est plafonné ; au-delà, les services gratuits sont suspendus sans moyen
  de paiement. 4 invités à 256 kbit/s consomment environ 0,46 Go par heure.

## Étape suivante

1. Déployer le relais (`render.yaml`) et tester avec deux téléphones.
2. Réglages de qualité (128 / 256 kbit/s) pour économiser le trafic.
3. Lecture des invités dans un service de premier plan.
