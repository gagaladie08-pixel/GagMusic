# Skill 11 — L'art du code en 2026

> Deux parties. **A** : dix règles pour coder avec une IA en 2026, tirées de ce qui a
> réellement cassé puis réussi dans GagMusic. **B** : vingt conseils de grands
> programmeurs, chacun avec **auteur, source datée et application concrète** à ce projet,
> plus l'anti-patron qui le trahit.
>
> Règle de la fiche : **aucune citation inventée**. Quand l'attribution est douteuse,
> c'est écrit (voir la section « Citations à ne pas propager » à la fin).

---

# Partie A — Dix règles pour coder avec l'IA en 2026

L'IA écrit vite du code plausible. Le danger n'est pas qu'elle écrive mal : c'est
qu'elle écrive **convaincant mais faux**, et que rien dans le projet ne le remarque.
Ces dix règles viennent de défauts observés dans ce dépôt, pas d'une théorie.

### A1 — La preuve passe avant la prose

Un correctif vaut ce que vaut le test qui échoue **sans** lui. Sur les cinq étapes de
2026, chaque correctif a été livré avec un test unitaire nommé d'après le bug
(`LyricWindowTest`, `QueueOperationsTest`, `TrackIndexTest`). Quand la CI a échoué sur
`QueueOperationsTest`, le test fautif a été corrigé — pas l'assertion supprimée.

❌ *Anti-patron* : « le code compile, donc c'est bon ». Compiler ne prouve rien.
✅ *Application* : `scripts/verify-project.py` + `./gradlew testDebugUnitTest` avant de dire « fini ».

### A2 — Le compilateur n'est pas le juge, la CI l'est

La sandbox n'a ni JDK ni SDK Android. Deux échecs réels sont passés inaperçus
localement : `@file:OptIn(ExperimentalFoundationApi::class)` manquant pour
`combinedClickable`, et `Charsets.forName` qui n'existe pas en Kotlin (c'est
`java.nio.charset.Charset.forName`). Les deux ont été trouvés par GitHub Actions.

✅ *Application* : pousser, attendre le verdict, lire le log qui casse. Ne jamais
annoncer un succès qu'on n'a pas lu.
❌ *Anti-patron* : déclarer « vert » parce qu'aucune erreur n'est apparue en local.

### A3 — Un commit = une cause + le test qui l'aurait attrapée

Le message de commit de GagMusic suit un format : **cause** (le défaut réel), **correctif**,
**preuve** (le test). C'est lisible par un humain dans six mois, et ça oblige à savoir
*pourquoi* on a touché au code.

✅ *Exemple* : `fix(test): la borne vide comparait la file entière à une liste vide`.
❌ *Anti-patron* : `wip`, `fix stuff`, `update`.

### A4 — Ne pas réécrire en aveugle : éditer ce qu'on a lu

Un script de réécriture globale de `PlayerCoverPage` a échoué (`ValueError`, aucun
write) et laissé le fichier dans un état **qui ne compilait pas**, parce que deux
références avaient déjà été ajoutées. Leçon : sur du Kotlin de 300 lignes, on remplace
des blocs **identifiés par leur contexte exact**, pas par des marqueurs supposés.

✅ *Application* : `edit_file`/remplacement ciblé, puis vérification de l'équilibre
des accolades et parenthèses avant de pousser.
❌ *Anti-patron* : « je régénère tout le fichier, ce sera plus propre ».

### A5 — L'IA propose, l'utilisateur tranche l'irréversible

Trois décisions ne se délèguent pas : **clé de signature**, **identité de l'application**
(`com.gagmusic.app`), **licence**. Le projet a déjà perdu une clé de signature une fois —
c'est irréversible et ça a coûté toutes les mises à jour. Idem pour la licence de
namida-nova : l'EULA interdit le rebrand, donc on lit pour comprendre et on écrit du
Kotlin original, **zéro ligne copiée**.

✅ *Application* : dire explicitement ce qui est irréversible, et demander avant.
❌ *Anti-patron* : « j'ai supposé que… » sur une décision qu'on ne peut pas défaire.

### A6 — Lire le code de l'autre pour comprendre, jamais pour copier

Namida (Dart/Flutter) a servi de référence pour la file d'attente : recherche, retour
au morceau courant, lignes jouées estompées, swipe + Annuler. Rien n'a été porté
littéralement — Media3 n'a pas de `NamidaReordererableListener`, et le langage diffère.
Ce qui se transpose, c'est **l'intention**, pas la syntaxe.

✅ *Application* : noter la décision observée (« joués à 30 % d'opacité »), l'implémenter
avec les primitives de la plateforme.
❌ *Anti-patron* : traduire fichier par fichier et se retrouver avec du Dart en Kotlin.

### A7 — Les hypothèses coûteuses se mesurent, pas se devinent

Le mojibake (`BeyoncÃ©`, `Jâ€™ai vu`) a d'abord été « corrigé » par une liste de
marqueurs (`Ã`, `â€™`…). Rejeté : le taux de faux positifs sur de l'ISO-8859-1 légitime
était inacceptable. La règle retenue est **structurelle** : détecter une séquence
UTF-8 valide réinterprétée octet par octet, sans jamais toucher aux fichiers audio.

✅ *Application* : quand deux solutions existent, écrire la règle qui explique *pourquoi*,
pas la liste qui masque les symptômes.
❌ *Anti-patron* : ajouter un cas spécial à chaque nouveau bug.

### A8 — Le périmètre se réduit, il ne s'élargit pas en silence

Une étape = un objectif. L'étape 5 (persistance + perf) ne devait pas toucher à
l'interface ; l'étape 3 ne devait pas refaire la file d'attente. Quand un test
d'instrumentation dépend d'une signature qui change, **on adapte le test**, on ne
déplace pas la frontière.

✅ *Application* : un commit par étape, message = cause + test.
❌ *Anti-patron* : « tant que j'y suis, je refactorise aussi le voisin ».

### A9 — Écrire pour le prochain lecteur, humain ou modèle

Le commentaire utile explique une **décision**, jamais une évidence :
`// The cover takes the free space; the lyric window and the actions keep a fixed place
at the bottom` dit *pourquoi* la mise en page est ainsi. Un nom de variable
(`repeatReplaysPrevious`, `refreshIfStale`) dit *ce que* la fonction fait.

✅ *Application* : le code se lit sans le chat qui l'a produit.
❌ *Anti-patron* : `// TODO: fix`, `// temporary`, commentaire qui contredit le code.

### A10 — Dire ce qui n'est pas fait

Le README ne doit pas mentir sur le périmètre : un APK de **test** signé avec une clé
debug éphémère n'est pas une release de production ; un émulateur qui ne démarre pas
(infra) n'est pas « tests instrumentés verts ». Cette fiche elle-même dit ce qu'elle
n'a pas vérifié.

✅ *Application* : distinguer « fait, prouvé par CI » / « fait, non vérifié » / « pas fait ».
❌ *Anti-patron* : présenter une intention comme une livraison.

---

# Partie B — Vingt conseils, sources datées, application à GagMusic

Chaque entrée : **conseil**, **auteur + source datée**, **ce que ça a changé ici**,
**l'anti-patron** qui le trahit. Les attributions douteuses sont signalées.

### B1 — Mesurer avant d'optimiser, et optimiser le 3 % qui compte
> « We *should* forget about small efficiencies, say about 97% of the time: premature
> optimization is the root of all evil. Yet we should not pass up our opportunities in
> that critical 3%. »

**Donald E. Knuth**, *Structured Programming with go to Statements*, ACM Computing
Surveys 6(4), décembre 1974, p. 268.

*Application* : on n'a pas « optimisé » au hasard. On a mesuré le coût réel : un scan
MediaStore + ouverture de **chaque** fichier audio à chaque `onResume`. Le correctif
(index persisté + scan différentiel) attaque exactement cette boucle chaude.
*Anti-patron* : micro-optimiser les allocations de Compose pendant que l'app relit
500 fichiers ID3 à chaque retour d'arrière-plan.

### B2 — Un profil, pas une intuition
> « You can't tell where a program is going to spend its time. Bottlenecks occur in
> surprising places, so don't try to second guess and put in a speed hack until you've
> proven that's where the bottleneck is. »

**Rob Pike**, *Notes on Programming in C*, 21 février 1989, règle 1.

*Application* : le goulot n'était pas la lecture des pochettes mais le **parse de tags**
par fichier. C'est le diff sur `taille:date_modified` qui l'a rendu visible : seuls les
fichiers modifiés méritent une relecture.
*Anti-patron* : ajouter un cache avant d'avoir identifié ce qui coûte.

### B3 — Les données d'abord, les algorithmes ensuite
> « Data dominates. If you've chosen the right data structures and organized things
> well, the algorithms will almost always be self-evident. »

**Rob Pike**, *Notes on Programming in C*, 1989, règle 5 (qui renvoie à Brooks,
*The Mythical Man-Month*, p. 102).

*Application* : `IndexedTrack(track, revision)` + `Map<String, Track>` ont supprimé un
`firstOrNull { it.id == id }` linéaire **et** le double calcul des groupes
artistes/albums (`CatalogIndex`).
*Anti-patron* : garder une `List<Track>` et chercher dedans à chaque recomposition.

### B4 — La simplicité est une condition de la fiabilité
> « …there are two ways of constructing a software design: One way is to make it so
> simple that there are *obviously* no deficiencies and the other way is to make it so
> complicated that there are no *obvious* deficiencies. The first method is far more
> difficult. »

**C. A. R. Hoare**, conférence Turing 1980, *The Emperor's Old Clothes*, CACM 24(2),
février 1981, p. 81.

*Application* : la fenêtre de paroles est une **fonction pure** (`lyricWindow`) plus un
rendu de 20 lignes — pas un moteur de karaoké mot par mot. Simple, testable, suffisant.
*Anti-patron* : importer la complexité de Namida (masque de balayage, halo gaussien)
pour trois lignes de texte.

### B5 — Tester montre la présence des bugs, jamais leur absence
> « Program testing can be used to show the presence of bugs, but never to show their
> absence! »

**Edsger W. Dijkstra**, *Notes on Structured Programming* (EWD249), août 1969, section 3.

*Application* : 288 tests verts ne prouvent pas que GagMusic est correct. C'est
pourquoi les tests visent **les cas limites** : index hors bornes, ligne vide dans les
paroles, file vide, JSON corrompu, version de schéma future.
*Anti-patron* : « ça passe, donc ça ne peut pas casser ».

### B6 — Rendre les états illégaux impossibles à écrire
> « Make illegal states unrepresentable. »

**Yaron Minsky**, *Effective ML*, Jane Street, 2011 (formulation devenue canonique).

*Application* : `RepeatMode` est une énumération (`OFF/ALL/SHUFFLE/ONE/TIMES`), pas un
`boolean` + un entier libre ; `RepeatTimesCounter` encapsule le budget de rejeux ;
`TrackIndexCodec.decode` renvoie `null` plutôt qu'un index à moitié valide.
*Anti-patron* : deux booléens `isRepeating` / `isShuffling` qui peuvent être vrais
en même temps.

### B7 — Le meilleur code est celui qui n'existe pas
> En substance : la suppression de code fait partie du travail.

**Ken Thompson**, cité pour « One of my most productive days was throwing away 1000
lines of code » — **attribution large, sans source primaire datée** : à traiter comme
une maxime de culture, pas comme une citation prouvée.

*Application* : l'étape 3 a **supprimé** un chemin de rendu (le titre en double), pas
ajouté une condition d'affichage supplémentaire.
*Anti-patron* : « ajouter un flag pour masquer le doublon ».

### B8 — Faire marcher, faire juste, faire vite — dans cet ordre
> « the strategy is definitely: first make it work, then make it right, and, finally,
> make it fast. »

**Stephen C. Johnson & Brian W. Kernighan**, *The C Language and Models for Systems
Programming*, Byte, août 1983. Souvent attribué à Kent Beck — l'idée est la même, la
formulation est plus ancienne.

*Application* : les 5 étapes ont été livrées dans cet ordre — comportement d'abord
(encodage, répétition, lecteur, file), performance en dernier (index, diff).
*Anti-patron* : optimiser l'index **avant** que la file d'attente n'existe.

### B9 — La duplication coûte moins cher que la mauvaise abstraction
> « duplication is far cheaper than the wrong abstraction »

**Sandi Metz**, RailsConf 2014, repris dans *The Wrong Abstraction*, 20 janvier 2016.

*Application* : l'étape 5 a extrait `CatalogIndex` **quand** deux écrans se sont mis à
calculer la même chose, pas avant. Les deux premières occurrences ont coexisté.
*Anti-patron* : créer `QueueRow` générique réutilisé par 4 écrans aux besoins
différents, puis y ajouter six paramètres.

### B10 — Ne te répète pas — mais « connaissance », pas « caractères »
> « Every piece of knowledge must have a single, unambiguous, authoritative
> representation within a system. »

**Andrew Hunt & David Thomas**, *The Pragmatic Programmer*, Addison-Wesley, 1999
(principe DRY). Le mot clé est **knowledge** : une règle métier, pas une boucle qui
ressemble à une autre.

*Application* : une seule autorité pour la persistance du mode de répétition
(`gagmusic_playback`, relue par le ViewModel **et** le service), une seule pour l'index
(`MusicRepository.storeIndex`).
*Anti-patron* : deux endroits qui écrivent `repeat_mode` avec des valeurs différentes.

### B11 — Les commentaires expliquent le pourquoi ; le code dit le comment
> « If your code needs a comment to be understood, it would be better to rewrite it so
> it's easier to understand. »

**Rob Pike**, *Notes on Programming in C*, 1989, section « Comments ».

*Application* : `lyricWindow()` n'a pas besoin de commentaire pour être lue ;
le commentaire de `PlayerCoverPage` explique la **contrainte** (ne pas déplacer le
transport), pas la syntaxe.
*Anti-patron* : `// boucle sur les titres` au-dessus d'un `for (track in tracks)`.

### B12 — Un nom doit dire l'intention
> « Any fool can write code that a computer can understand. Good programmers write
> code that humans can understand. »

**Martin Fowler**, *Refactoring: Improving the Design of Existing Code*, 1999, p. 15.

*Application* : `refreshIfStale`, `removeFromQueue` (retourne l'élément + son index
pour l'annulation), `needsTagRead`, `played`/`current` dans la file.
*Anti-patron* : `doRefresh2`, `handleData`, `flag`.

### B13 — Parler est bon marché, montrer le code est mieux
> « Talk is cheap. Show me the code. »

**Linus Torvalds**, liste de diffusion linux-kernel, 25 août 2000.

*Application* : les cinq étapes ont produit du code poussé et une CI verte, pas un
document d'intention. La « preuve » jointe à chaque étape est le numéro de run.
*Anti-patron* : annoncer « ça devrait fonctionner » sans pousser.

### B14 — L'ajout de personnes à un projet en retard le retarde
> « Adding manpower to a late software project makes it later. »

**Fred Brooks**, *The Mythical Man-Month*, 1975 (loi de Brooks ; Brooks lui-même la
qualifie d'« outrageous oversimplification »).

*Application* : une IA de plus sur une étape floue ne la termine pas plus vite — la
séquence texte → répétition → lecteur → file → perf a été respectée parce que chaque
étape dépend de la précédente. La communication coûte plus que la parallélisation ne
rapporte.
*Anti-patron* : lancer cinq agents sur cinq fichiers qui se compilent ensemble.

### B15 — La dette technique se rembourse ou se compound
> « Every minute spent on not-quite-right code counts as interest on that debt. »

**Ward Cunningham**, *The WyCash Portfolio Management System*, OOPSLA '92, mars 1992
(première trace du terme « technical debt »).

*Application* : la file d'attente de GagMusic était de la dette assumée (pas de `key`,
pas de retrait, recherche linéaire par ligne). Elle a été remboursée **avant** d'ajouter
la persistance, pas après.
*Anti-patron* : empiler une sixième fonctionnalité sur `ModalBottomSheet` + `ListItem`.

### B16 — Deux lignes de code pour un cas spécial valent mieux qu'une abstraction spéculative
> « When in doubt, use brute force. »

**Ken Thompson**, maxime citée notamment dans la collection `fortune` de Plan 9 (1992) —
**source primaire non datée**, à citer comme maxime.

*Application* : le réordonnancement de la file passe par deux boutons monter/descendre
au lieu d'un drag & drop avec état de réordonnancement, qui entrerait en conflit avec
les gestes du lecteur. Simple, testé (`QueueOperationsTest`), suffisant.
*Anti-patron* : implémenter un `ReorderableLazyColumn` complet pour une feuille modale.

### B17 — Le prix de la fiabilité, c'est la simplicité
> « The price of reliability is the pursuit of the utmost simplicity. It is a price
> which the very rich find most hard to pay. »

**C. A. R. Hoare**, *The Emperor's Old Clothes*, CACM 24(2), 1981, p. 82.

*Application* : `TrackIndexCodec` refuse une version inconnue et renvoie `null` au lieu
de tenter une migration spéculative : en cas de doute, on rescane. Pas de format
« intelligent » qui pourrait corrompre l'affichage.
*Anti-patron* : un format binaire maison qui doit être versionné, migré et testé pour
économiser 200 ms au démarrage.

### B18 — Rendez l'état illégal impossible, pas seulement improbable
> « I call it my billion-dollar mistake. It was the invention of the null reference in 1965. »

**Tony Hoare**, *Null References: The Billion Dollar Mistake*, QCon London, 2009.

*Application* : `lyricWindow()` est **total** : liste vide, index hors bornes, ligne
vide — tous les cas renvoient une fenêtre valide (éventuellement vide), jamais une
exception. Le rendu décide quoi afficher, pas la logique.
*Anti-patron* : `lines[active]` sans vérification, protégé par « en pratique, active
est toujours valide ».

### B19 — Écrire pour les humains qui liront, pas pour la machine qui exécute
> « programs must be written for people to read, and only incidentally for machines to
> execute. »

**Harold Abelson & Gerald Jay Sussman** (avec Julie Sussman), *Structure and
Interpretation of Computer Programs*, préface de la 1ʳᵉ édition, MIT Press, 1985.

*Application* : `QueueSheet` est lisible sans commentaire : `played`/`current` sont des
paramètres nommés, les lambdas `onMoveUp`/`onRemove` disent ce qu'elles font. L'IA
génère souvent du code dense ; ici la densité est dans la logique, pas dans les noms.
*Anti-patron* : une seule expression de 200 caractères avec cinq lambdas imbriquées.

### B20 — Enlevez la complexité, ne la déplacez pas
> « Fools ignore complexity. Pragmatists suffer it. Some can avoid it. Geniuses remove
> it. »

**Alan J. Perlis**, *Epigrams on Programming*, epigramme 58, SIGPLAN Notices 17(9),
septembre 1982, p. 7–13.

*Application* : le doublon de titre a été **supprimé** (l'en-tête n'est plus composé en
immersif) au lieu d'être caché derrière une condition de style. Et l'index persisté a
supprimé le besoin de re-parser les tags plutôt que d'accélérer le parseur.
*Anti-patron* : masquer le problème avec `alpha(0f)` ou un `if` de plus.

---

# Citations à ne pas propager (vérifiées)

Ces phrases circulent partout ; elles sont fausses ou mal attribuées. Les répéter
coûte de la crédibilité.

| Phrase | Ce qu'il faut savoir |
|---|---|
| « L'optimisation prématurée est la racine de tout mal » attribuée à **Hoare** | La formulation est de **Knuth** (1974). Knuth l'a lui-même appelée « Hoare's dictum » en 1989 ; Hoare a répondu ne pas s'en souvenir et l'a peut-être attribuée à Dijkstra. La phrase anglaise est de **Knuth** ; l'idée est « culture commune ». |
| « Debugging is twice as hard as writing the code… » version « therefore, by definition, not smart enough » | **Apocryphe**. La version sourcée est : « Everyone knows that debugging is twice as hard as writing a program in the first place. So if you're as clever as you can be when you write it, how will you ever debug it? » — Kernighan & Plauger, *The Elements of Programming Style*, 2ᵉ éd., 1978. |
| « Simplicity is prerequisite for reliability » citée comme une phrase exacte de Dijkstra | La **source exacte n'a pas été retrouvée** : EWD498 (1975) cité partout ne la contient pas textuellement. À traiter comme un aphorisme **attribué**, pas comme une citation prouvée. Utiliser à la place Hoare 1981 (B4/B17). |
| « One of my most productive days was throwing away 1000 lines of code » | **Ken Thompson**, très largement repris, **sans source primaire datée**. Maxime, pas citation vérifiée. |
| « When in doubt, use brute force » | **Ken Thompson**, circulait dans la collection `fortune` de Plan 9 (1992) ; pas de publication originelle identifiée. |
| « Make it work, make it right, make it fast » attribuée à **Kent Beck** | Formulation antérieure : **Johnson & Kernighan**, Byte, août 1983. Beck a popularisé l'idée via TDD (« make it run, make it right »), pas la phrase. |
| « Any fool can write code… » | Bien de **Martin Fowler**, 1999, p. 15 — celle-ci est sûre. Attention à ne pas la dater « 2018 » (année d'un tweet, pas de la source). |
| « C'est plus facile de demander pardon que la permission » (Grace Hopper) | Hopper l'a **popularisée** (Chips Ahoy, juillet 1986) ; l'expression est attestée depuis le XIXᵉ siècle. |
| « Je ne crois pas aux ordinateurs, je ne crois qu'aux logiciels » et autres perles « Steve Jobs » | Non vérifiées. Ne pas les utiliser comme citation de programmeur. |

---

## Checklist de ce skill

- [ ] Chaque affirmation technique a une **preuve** (test, run CI, fichier précis)
- [ ] Chaque citation a **auteur + œuvre + date** (ou est signalée comme apocryphe)
- [ ] Les correctifs citent la **cause** réelle, pas seulement le symptôme
- [ ] Ce qui n'est **pas** fait est écrit noir sur blanc
- [ ] Aucune ligne de code copiée d'un projet sous licence restrictive
- [ ] Les noms de fichiers et numéros de ligne cités existent encore dans le dépôt
