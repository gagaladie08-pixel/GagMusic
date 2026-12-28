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
  applique la même règle : tous tombent sur le même instant. Le décodeur AAC est configuré comme le fait
  ExoPlayer : un `csd-0` (AudioSpecificConfig AAC-LC, 2 octets) construit par `AdtsHeader`, puis les trames
  AAC brutes, l'en-tête ADTS retiré (`AdtsHeader.payload`). `KEY_IS_ADTS` seul ne suffit pas : sans
  AudioSpecificConfig, le décodeur Android échoue ou sort du silence.
- **Adresse du serveur** : saisie dans l'onglet (« Serveur »), enregistrée sur le téléphone, toujours
  en `wss://` (les adresses non chiffrées sont refusées).

## Parcours de l'onglet

1. **Accueil** : deux choix, *Créer* ou *Rejoindre*. L'adresse du serveur et le test de capture sont rangés dans « Avancé ».
2. **Créer** : nom d'utilisateur et **mot de passe de session facultatif** (pas de comptes : le mot de passe
   ne sert qu'à protéger cette session, il n'est ni enregistré sur le téléphone ni renvoyé aux invités ;
   le serveur n'en garde qu'une empreinte SHA-256 en mémoire).
3. **Salle d'attente** (hôte) : code à partager. Elle s'ouvre sur le lecteur dès que le premier invité arrive,
   et le lecteur reste ouvert si tout le monde repart.
4. **Rejoindre** : code, nom, mot de passe si la session en a un.
5. **Session** : membres en haut, pochette au centre, paroles synchronisées (les trois lignes de l'app),
   titre et artiste. L'hôte a un lecteur réduit (précédent, lecture/pause, suivant, barre de position) qui pilote
   son vrai lecteur ; l'invité voit le même écran sans commandes, avec une barre de progression.

L'hôte envoie au relais le **morceau** (titre, artiste, durée, pochette réduite à 400 px en JPEG, paroles et
minutage) puis l'**état du lecteur** (lecture/pause, position) à chaque changement et toutes les 3 s. L'invité
extrapole la position entre deux messages. Tout ce qui s'affiche est décalé de 4 s (`PARTY_DELAY_MS`), comme le
son, pour que l'image ne devance pas la musique. Un invité qui arrive en cours de route reçoit le dernier
morceau et le dernier état.

Les paroles de l'hôte sont montrées aux invités : acceptable pour un petit groupe privé, à reconsidérer avant
toute diffusion plus large.

**Messages écrits.** Le bouton « Messages » (avec le nombre de messages non lus) remplace le lecteur par la
conversation ; « Lecteur » ou le bouton retour revient à la pochette. Chaque membre, hôte compris, peut écrire.
Les messages ne sont **pas retardés** : ils n'ont rien à voir avec le son, donc ils arrivent aussitôt. Le serveur
met lui-même le nom de l'expéditeur (personne ne peut écrire au nom d'un autre), limite chaque message à
500 caractères et chaque personne à 5 messages par 5 secondes, garde les 30 derniers pour les nouveaux
arrivants et les oublie à la fin de la session. L'application en garde 100 au plus et n'affiche jamais deux
fois le même message.

Pas encore fait : voix en direct (elle exigerait la permission micro, aujourd'hui interdite par le projet,
et un trajet à faible latence distinct de la musique).

## Ce qui est testé, et ce qui ne l'est pas

Testé automatiquement : règles de session, protocole, horloge, adresse, en-têtes ADTS, regroupement
des trames, état du lecteur côté invité, serveur (31 tests), messages écrits. **Pas encore éprouvé sur un téléphone** :
l'encodage et la lecture réels, la synchronisation entre invités, l'affichage des écrans de session,
le comportement avec l'écran éteint.

## Limites connues

- Un invité doit garder l'application ouverte : la lecture n'est pas encore dans un service de premier plan.
- La synchronisation est au mieux de quelques dizaines de ms, plus le retard propre à chaque téléphone.
- Offre gratuite de Render : le service s'endort après 15 min sans trafic (réveil d'environ 1 min), et
  le trafic sortant du mois est plafonné ; au-delà, les services gratuits sont suspendus sans moyen
  de paiement. 4 invités à 256 kbit/s consomment environ 0,46 Go par heure.

## Étape suivante

1. Essayer avec deux téléphones (le relais est sur Render, `render.yaml`).
2. Réglages de qualité (128 / 256 kbit/s) pour économiser le trafic.
3. Lecture des invités dans un service de premier plan.
4. Voix en direct, après décision sur la permission micro.

## Messages vocaux (écran Messages)

Demandés par l'utilisateur le 28/12/2026 : la permission `RECORD_AUDIO` est désormais déclarée, pour eux seuls,
et demandée au premier appui sur le micro. Un vocal dure 60 s au plus (AAC mono 24 kbit/s), part par le relais
(`t: voice`), et se lit automatiquement chez les autres, un à la fois, musique baissée. « Lecture auto » se coupe
sur chaque téléphone. Le relais doit être à jour : il annonce `voice: true` à la création et à l'arrivée.
La voix en direct reste non faite.

## À faire (noté le 28/12/2026, demandé par l'utilisateur)

1. Hôte au téléphone verrouillé : les invités risquent de garder l'ancien titre et les anciennes paroles, car
   l'envoi part de l'écran (`GagApp`). Déduit du code, non testé.
2. Coupure réseau : reconnexion automatique, au lieu de fermer la session.
3. Invité hors de l'application : lecture en arrière-plan, sinon le son peut s'arrêter.
4. Données mobiles : choix de qualité 128 ou 256 kbit/s, **128 par défaut** (le défaut est déjà à 128, le choix reste à faire).
