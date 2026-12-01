# FANIX CONNECT — V0.1.0

Application Android qui relie plusieurs téléphones sur le même Wi-Fi, **sans Internet**, sans compte et sans serveur.
Chaque téléphone est à la fois hôte et client : aucun n'est le « serveur ».

## Ce que fait la V0.1

- Détection automatique des autres téléphones FANIX CONNECT (NSD / DNS-SD).
- Connexion TCP chiffrée (AES-256-GCM), protégée par un **code famille** (4 à 8 chiffres) identique sur tous les téléphones.
- Voyants : **vert** = connexion vérifiée (échange PING/PONG réussi), **rouge** = absent ou ne répond plus, **orange** = connexion en cours, **cyan animé** = recherche.
- Détection d'une coupure en 9 secondes maximum, reconnexion automatique.
- 5 zones : Accueil, Appareils, Recherche (radar), Réseau, Réglages. Mode sombre / clair.
- Service en arrière-plan avec notification, pour rester connecté écran éteint.
- Aucune donnée n'est envoyée sur Internet. (Android impose la permission « Internet » pour tout accès réseau, y compris local.)

Messagerie, fichiers, appels : volontairement absents (V0.2 et suivantes). L'architecture est prête pour les accueillir.

## Obtenir l'APK avec GitHub (rien à installer sur le PC)

1. Créez un compte gratuit sur https://github.com
2. Cliquez sur **+** (en haut à droite) puis **New repository**. Nom : `fanix-connect`. Validez avec **Create repository**.
3. Sur la page du dépôt, cliquez sur **uploading an existing file**.
4. **Décompressez le ZIP** sur votre PC, ouvrez le dossier `FanixConnect`, sélectionnez **tout son contenu** (dossiers `app`, `.github`, fichiers `build.gradle.kts`, etc.) et glissez-le dans la page GitHub. Attendez la fin de l'envoi, puis **Commit changes**.
5. Ouvrez l'onglet **Actions**. Une ligne « Build APK » démarre toute seule. Attendez 5 à 10 minutes (la première fois) jusqu'à la coche verte.
6. Cliquez sur cette ligne, descendez en bas de la page, section **Artifacts**, et téléchargez **FanixConnect-APK**. C'est un ZIP qui contient `app-release.apk`.

> Si l'onglet Actions ne montre rien : le dossier caché `.github` n'a pas été envoyé. Faites **Add file → Create new file**, tapez comme nom `.github/workflows/build.yml` (les `/` créent les dossiers) et collez le contenu du fichier `.github/workflows/build.yml` du ZIP, puis **Commit**.
>
> Si la ligne devient rouge : cliquez dessus, ouvrez l'étape en erreur, copiez le message rouge et envoyez-le à Claude.

## Installer l'APK sur un téléphone

1. Copiez `app-release.apk` sur le téléphone (câble USB, Bluetooth, Drive…).
2. Ouvrez le fichier. Android demande d'autoriser l'installation depuis cette source : acceptez.
3. Si Play Protect affiche un avertissement, choisissez « Installer quand même » : l'application n'est pas publiée sur le Play Store.

## Utilisation avec 2 téléphones ou plus

1. Connectez **tous les téléphones au même Wi-Fi** (Internet peut être coupé).
2. Ouvrez FANIX CONNECT. Au premier lancement, choisissez le **même code famille** sur chaque téléphone.
3. Autorisez les notifications si Android le demande.
4. Les téléphones apparaissent dans l'onglet **Appareils** et passent au vert en quelques secondes.
5. Pour changer le nom d'un téléphone : **Réglages**.

Conseils : désactivez l'économiseur de batterie pour FANIX CONNECT. Certains routeurs ont une option « isolation des clients / AP isolation » qui empêche les téléphones de se voir : elle doit être désactivée.

## Tests à faire sur de vrais téléphones

Cochez au fur et à mesure (rien n'a encore été testé sur du matériel réel) :

- [ ] Téléphone A détecte le téléphone B
- [ ] Téléphone B détecte le téléphone A
- [ ] Trois téléphones détectés en même temps
- [ ] Internet coupé sur le routeur, Wi-Fi actif : la connexion fonctionne
- [ ] Un téléphone éteint passe au rouge
- [ ] Un téléphone qui revient sur le réseau est redétecté et reconnecté
- [ ] Le voyant vert n'apparaît qu'après une vraie connexion
- [ ] Le bouton Actualiser fonctionne
- [ ] Un téléphone avec un mauvais code famille est refusé (compteur « Connexions refusées » dans Réseau)
- [ ] L'application fonctionne sur deux modèles Android différents

## Structure du projet

```
app/src/main/java/com/fanix/connect/
├── MainActivity.kt, FanixApp.kt
├── core/       Prefs (réglages), Crypto (AES-GCM), NetInfo (Wi-Fi/IP), Notifier
├── services/   ConnectionManager (découverte + serveur TCP + client TCP + surveillance), FanixService
└── ui/         Theme, Components (radar, voyants, logo), Screens (5 zones + code famille)
```

Technique : Kotlin, Jetpack Compose, Android 8.0 minimum, APK signé avec la clé de débogage Android (installable directement).
