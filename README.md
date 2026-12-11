# NinePNJ

Application Android simple pour Ninebot G3 / F3 : connexion BLE + affichage de la navigation Google Maps sur l'écran de la trottinette.

Basée techniquement sur [sfw9/g3-connect](https://github.com/sfw9/g3-connect) (bridge Android / navigation Maps + protocole BLE).

## Ce que fait l'app

- Connexion Bluetooth à la trottinette (appairage par bouton Power).
- Lecture des instructions Google Maps (notification Android) et envoi sur l'écran G3.
- Démarrage/arrêt automatique de la navigation.
- Réglages de base (accélération sport, affichage autonomie) avec relecture.
- Langue : langue de l'appareil par défaut, changeable dans l'app.

## Important / légal

- **Licence du code source amont** : le dépôt `sfw9/g3-connect` ne contient pas de fichier LICENSE au moment de cette dérivation. Sans licence explicite, le droit d'auteur s'applique par défaut (pas d'autorisation automatique de redistribution/publication commerciale). **Avant publication Play Store / distribution publique, obtenir l'autorisation écrite de l'auteur ou une licence explicite.**
- Composants tiers : OpenDash / KTM-Nav-GEN3 (MIT), TensorFlow Lite (Apache 2.0) (voir `srcbase/licenses/`).
- Marque : Ninebot/Segway sont des marques de leurs propriétaires ; l'app ne doit pas laisser penser qu'elle est officielle.
- Aucune modification moteur/vitesse/région/firmware. Test matériel requis.

## Build

```bash
JAVA_HOME=/path/to/jdk21 ./gradlew :app:assembleDebug
```
