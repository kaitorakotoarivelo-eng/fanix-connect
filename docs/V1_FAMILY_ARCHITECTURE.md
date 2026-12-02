# FANIX CONNECT V1 — Architecture de la version famille

## Objectif produit

Faire évoluer la V0.1 existante sans casser sa découverte LAN ni son indicateur de connexion vérifiée.

Contraintes confirmées :
- 8 téléphones maximum dans une famille.
- Fonctionnement sur le même Wi-Fi, même sans accès Internet.
- Aucun compte, cloud, serveur externe, STUN/TURN ou relais Internet requis pour le mode LAN.
- Code famille/PIN pour rejoindre le réseau privé.
- Historique conservé sur chaque téléphone.
- Messages privés et conversations de groupe, photos/fichiers, appels audio individuels et de groupe.
- Interface française, futuriste, animations sobres, états réseau explicites.

## État de départ vérifié

La branche `main` contient V0.1.0 :
- Kotlin + Jetpack Compose, minSdk 26, Java 17.
- Découverte NSD/DNS-SD (`_fanixconnect._tcp.`), serveur et client TCP sur chaque téléphone.
- Sessions chiffrées AES-GCM et surveillance PING/PONG.
- Service Android au premier plan.
- Cinq écrans : Accueil, Appareils, Recherche, Réseau, Réglages.

Les fonctions de messagerie, pièces jointes et appels ne sont pas encore présentes. La V0.1 doit rester installable comme version de secours.

## Architecture cible

### 1. Transport LAN
Conserver NSD et TCP comme couche de transport. Ajouter un protocole de trames versionné :
- longueur maximale vérifiée avant allocation ;
- version, type, identifiant de message, expéditeur, destinataire et charge utile ;
- lecture/écriture sérialisées par session ;
- délais d'attente, limites de débit et fermeture propre ;
- reconnexion avec reprise des messages en attente ;
- compatibilité explicite entre versions de protocole.

Ne jamais traiter une simple découverte NSD comme une authentification. Un appareil n'est « connecté » qu'après authentification de session.

### 2. Identité et sécurité
Le PIN familial sert à l'appairage initial, pas de secret permanent faible pour toutes les sessions.
- Appairage explicite avec code familial et confirmation sur les appareils.
- Identité cryptographique propre à chaque téléphone ; clés privées conservées avec Android Keystore.
- Échange de clés éphémères et clé de session distincte par liaison.
- AES-GCM avec nonce unique par clé et authentification des métadonnées.
- Liste locale des appareils approuvés, possibilité de révoquer un appareil perdu.
- Ne jamais journaliser PIN, clés, contenu de messages ou données privées.
- Migration depuis V0.1 : demander une nouvelle validation familiale avant d'activer le protocole sécurisé V1.

### 3. Messagerie et historique
- Messages privés et groupes (jusqu'à 8 membres).
- Identifiants uniques, horodatage, accusés de réception, états envoyé/reçu/lu.
- File d'attente hors ligne et déduplication lors de la reconnexion.
- Base Room locale sur chaque appareil ; historique conservé localement.
- Synchronisation contrôlée des nouveaux messages et métadonnées.
- La suppression locale ne supprime pas silencieusement les copies des autres téléphones.
- Les groupes ont un identifiant stable, une liste de membres et une version de membership.

### 4. Photos et fichiers
- Transfert direct téléphone-à-téléphone par blocs, reprise après interruption.
- Limites configurables de taille et d'espace, contrôle du type réel, noms de fichiers neutralisés.
- Stockage privé de l'application par défaut ; aperçu et partage via URI Android.
- Barre de progression, annulation, empreinte SHA-256 et vérification de l'intégrité.
- Pas d'envoi automatique de toute la galerie.

### 5. Audio
- WebRTC audio avec signalisation transportée par le réseau FANIX.
- Priorité aux candidats ICE de type host sur le LAN ; aucun service STUN/TURN externe obligatoire.
- Appel individuel d'abord, puis appel de groupe.
- Pour 8 participants, évaluer un relais local élu parmi les téléphones ; le maillage complet est une solution de repli à mesurer, car il multiplie les flux et la charge.
- Contrôles micro, haut-parleur, sortie audio, muet, quitter et état des participants.
- Un appel LAN ne doit pas être présenté comme fonctionnel si les candidats locaux ne peuvent pas établir le média.

## Écrans cibles

1. Accueil : état LAN, appareils actifs, raccourcis.
2. Discussions : liste des conversations, messages privés et groupes.
3. Conversation : texte, pièces jointes, accusés de réception.
4. Appels : appel privé, salle de groupe, participants et commandes audio.
5. Appareils : appareils approuvés, connexion et révocation.
6. Réglages : PIN/appairage, stockage, notifications, confidentialité.

## Ordre de réalisation et critères de validation

### Phase A — fondations de transport
- Introduire un protocole de trames versionné sans casser PING/PONG.
- Tests unitaires de trames tronquées, trop longues, inconnues et malformées.
- Vérifier 2, 3 puis 8 appareils sur un routeur sans Internet.

### Phase B — sécurité et appairage
- Identités et clés Android Keystore.
- Refus d'un appareil non approuvé, révocation et rotation de session.
- Tests de mauvaise PIN, rejeu, déconnexion et reconnexion.

### Phase C — messagerie
- Room, conversations, messages, groupes, accusés et file hors ligne.
- Tests de doublons, ordre, redémarrage et synchronisation.

### Phase D — fichiers
- Transfert par blocs, reprise, empreinte, limites et permissions.
- Tests avec photos réelles et coupures Wi-Fi.

### Phase E — audio
- Appels individuels LAN, puis groupe.
- Tests sur appareils physiques, latence, perte de paquets, batterie et Android en arrière-plan.

### Phase F — livraison
- Build debug installable via GitHub Actions.
- Rapport de tests et APK artifact.
- La version ne devient « complète et validée » qu'après tests réels ; ne pas annoncer une qualité d'appel de groupe non mesurée.

## Règles de livraison

- Travail sur une branche dédiée ; ne pas écraser `main` avant validation.
- Chaque étape doit compiler avant la suivante.
- Conserver la V0.1 comme APK de secours.
- Aucun secret, mot de passe ou clé de signature ne doit être commité.
- Toute fonction non testée sur de vrais téléphones doit être identifiée comme non validée.
