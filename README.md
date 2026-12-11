# ScootNav (G3 Maps Bridge)

Application Android simple pour Ninebot G3 / F3 : connexion BLE + affichage de la navigation Google Maps sur l'écran de la trottinette.

Basée sur le projet open-source [sfw9/g3-connect](https://github.com/sfw9/g3-connect) (bridge Android / navigation Maps + protocole BLE). Ce dépôt en reprend la base technique pour en faire une version plus propre, orientée navigation, avec interface traduite.

## Ce que fait l'app

- Connexion Bluetooth à la trottinette (appairage par bouton Power).
- Lecture des instructions Google Maps (notification Android) et envoi sur l'écran G3.
- Démarrage/arrêt automatique de la navigation.
- Réglages de base (accélération sport, affichage autonomie) avec relecture.

## Important

- Test matériel requis (trottinette réelle) pour valider l'affichage écran.
- Aucune modification moteur/vitesse/région/firmware.
- Clé d'appairage stockée localement sur le téléphone.

## Build

```bash
JAVA_HOME=/path/to/jdk21 ./gradlew :app:assembleDebug
```

## Crédits / licences

- Base navigation/BLE : [sfw9/g3-connect](https://github.com/sfw9/g3-connect)
- Reconnaissance d'icônes : OpenDash / KTM-Nav-GEN3 (MIT)
- TensorFlow Lite (Apache 2.0)
