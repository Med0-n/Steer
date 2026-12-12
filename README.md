# Steer

Application Android indépendante qui affiche les instructions de navigation Google Maps
sur l'écran d'une trottinette Ninebot MAX G3 / F3 Pro, et lit la télémétrie à bord.

**Steer est en lecture seule.** L'app n'écrit aucun réglage véhicule : pas de vitesse,
pas de région, pas d'accélération, pas de son, pas de firmware. Elle envoie uniquement
le flux d'affichage de navigation sur l'écran et lit quelques registres de télémétrie.

Application tierce indépendante, non affiliée à Segway-Ninebot.

## Fonctions

- Connexion Bluetooth à la trottinette (appairage par bouton Power).
- Navigation Google Maps sur l'écran, avec reconnaissance de la flèche par modèle
  embarqué (indépendant de la langue de Maps).
- Reconnexion automatique après une coupure ou une pause.
- Télémétrie : vitesse, batterie, autonomie, température, trajet.
- Interface FR / EN / DE / ES / IT, langue système par défaut.
- Export / import de la clé d'appairage.

## Réglages volontairement absents

Aucun réglage moteur, vitesse, région, accélération ou son. Ce n'est pas un outil de
débridage.

## Build

```bash
JAVA_HOME=/path/to/jdk21 ./gradlew :app:assembleDebug
```

## Crédits

- Approche navigation et protocole d'affichage : [sfw9/g3-connect](https://github.com/sfw9/g3-connect).
  Ce dépôt amont n'a pas de licence explicite : obtenir l'accord de l'auteur avant
  toute publication.
- Classificateur d'icônes et parsing des notifications : OpenDash / KTM-Nav-GEN3 (MIT).
- Flèches : Material Symbols Rounded (Apache 2.0).
- TensorFlow Lite (Apache 2.0).
- Ninebot / Segway sont des marques de leurs propriétaires respectifs.
