# frigateToTv

Application Android TV pour voir les caméras de [Frigate](https://github.com/blakeblackshear/frigate)
sur une télévision du réseau local. Pas de limite sur le nombre de caméras.

## Ce qu'elle fait

- Lit la liste des caméras dans Frigate, dans l'ordre choisi dans Frigate.
- Les affiche en mosaïque défilante. Chaque vignette visible se met à jour environ une fois par seconde.
- Ouvre une caméra en plein écran avec le direct (H.264 ou H.265, avec le son).
- Affiche en haut de la mosaïque le nombre d'activités des 2 derniers jours et les 10 dernières alertes en vidéo.
- Montre les événements récents d'une caméra quand on l'ouvre, et lit leur enregistrement.
- Montre des images fixes si le direct n'est pas disponible, et se reconnecte seule.

La mosaïque utilise des images, pas de la vidéo : une télévision ne sait décoder que quelques vidéos à la
fois. C'est ce qui permet d'afficher autant de caméras que vous voulez.

## Installer l'APK sur la télévision

Il faut Android TV 6 ou plus récent.

1. Copiez l'APK sur une clé USB, ou envoyez-le avec une application comme *Send Files to TV*.
2. Sur la télévision, ouvrez-le avec un gestionnaire de fichiers.
3. Autorisez ce gestionnaire de fichiers à installer des applications inconnues quand la télévision le demande.

Avec un ordinateur et `adb` : activez le débogage réseau dans les options pour les développeurs de la
télévision, puis lancez `adb connect ADRESSE_DE_LA_TV` et `adb install FrigateTV.apk`.

## Utiliser la télécommande

| Écran | Touche | Effet |
| --- | --- | --- |
| Adresse | OK | Se connecter |
| Mosaïque | Flèches | Choisir une caméra, défiler |
| Mosaïque | OK | Ouvrir la caméra en plein écran |
| Mosaïque | Haut depuis la première ligne | Dernières alertes, puis boutons « Colonnes » et « Serveur » |
| Alertes | OK | Lire l'enregistrement |
| Plein écran | Gauche, droite | Caméra précédente, suivante |
| Plein écran | Bas | Aller dans les événements de la caméra |
| Plein écran | Haut | Changer de qualité, si Frigate propose plusieurs flux |
| Plein écran | OK | Activer ou couper le son |
| Plein écran | Retour | Revenir à la mosaïque |
| Événements | Gauche, droite | Événement plus récent, plus ancien |
| Événements | OK | Lire l'enregistrement |
| Événements | Haut, retour | Revenir au direct |
| Enregistrement | Gauche, droite | Reculer, avancer de 5 secondes |
| Enregistrement | OK, haut | Pause, son |

## Côté Frigate

- **Port 5000.** L'application utilise l'accès sans connexion de Frigate. Ce port doit être publié sur le
  réseau local, par exemple avec `- "5000:5000"` dans `docker-compose.yml`. Il donne un accès complet à
  Frigate sans mot de passe : ne l'ouvrez jamais sur Internet.
- **go2rtc.** Le direct demande que la caméra soit déclarée dans `go2rtc.streams`. Sinon, le plein écran
  affiche des images fixes, environ deux par seconde.
- **Plusieurs qualités.** Déclarez-les dans `live.streams` de la caméra pour les choisir avec haut.
- **Événements et alertes.** L'application lit ceux de Frigate (0.14 ou plus récent). La vidéo demande que
  l'enregistrement soit activé dans Frigate (`record`). Sinon, l'image de l'événement s'affiche.
  « Activités » compte les alertes et les détections de la page *Review* de Frigate sur 48 heures.
- Les caméras désactivées ou masquées du tableau de bord de Frigate n'apparaissent pas.

## Compiler

Il faut un JDK 17 ou plus récent et le SDK Android 35.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:assembleRelease
```

L'APK est dans `app/build/outputs/apk/release/`. Sans `keystore.properties`, il est signé avec la clé de
débogage de votre ordinateur. Android refuse une mise à jour signée avec une autre clé que la version installée.

`tools/mock_frigate.py` simule un serveur Frigate pour essayer l'application sans caméras.
