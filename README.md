# frigateToTv

Application Android TV pour voir les caméras de [Frigate](https://github.com/blakeblackshear/frigate)
sur une télévision du réseau local. Pas de limite sur le nombre de caméras.

![La mosaïque : les dernières alertes en haut, les caméras en dessous](docs/captures/mosaique.jpg)

*Les caméras de cette page sont fictives : ce sont des dessins, affichés par les vrais écrans de l'application.*

## Visite guidée

### La mosaïque

C'est l'écran de départ, montré ci-dessus. Les flèches choisissent une caméra et OK l'ouvre en plein écran. En haut, l'application
compte les activités des 2 derniers jours et montre les 10 dernières alertes. Celles que vous n'avez pas encore
regardées portent la mention « Nouveau ». Le bouton « Alertes » masque ou affiche cette bande.

### Une caméra en plein écran

![La caméra Jardin en direct, avec ses boutons et ses événements récents](docs/captures/camera.jpg)

Gauche et droite passent d'une caméra à l'autre. OK ouvre les boutons : revoir, zoom, ronde et son. Bas mène
aux événements récents de cette caméra, et OK lit leur enregistrement.

### Une alerte arrive

![Un bandeau annonce une personne au portail](docs/captures/alerte.jpg)

Quand l'application est ouverte, un bandeau annonce la nouvelle alerte. OK ouvre la caméra, Retour ferme le bandeau.

### Revoir ce qui s'est passé

![La caméra Entrée en différé, avec la frise de la journée et les options](docs/captures/revoir.jpg)

« Revoir » remonte le temps dans les enregistrements. La frise montre les alertes de la journée : bas et haut
passent de l'une à l'autre, gauche et droite se déplacent de 30 secondes. Maintenez OK pour changer la vitesse,
garder la vidéo dans Frigate, zoomer ou couper le son.

### Tous les événements

![Les événements de toutes les caméras, avec les filtres](docs/captures/evenements.jpg)

Les filtres choisissent la caméra, l'objet et le jour. Le premier passe des événements aux alertes, aux alertes
non vues ou aux vidéos gardées.

### Plusieurs caméras ensemble

![Quatre caméras en direct sur le même écran](docs/captures/multi-vue.jpg)

La multi-vue montre deux ou quatre caméras en direct. Les autres sont sur les pages suivantes.

### Choisir les caméras affichées

![La liste des caméras, avec une caméra en premier et une caméra masquée](docs/captures/cameras.jpg)

Dans les réglages, OK met une caméra en premier ou la masque sur cette télévision.

## Ce qu'elle fait

- Lit la liste des caméras dans Frigate, dans l'ordre choisi dans Frigate.
- Les affiche en mosaïque défilante. Chaque vignette visible se met à jour environ une fois par seconde.
- Ouvre une caméra en plein écran avec le direct (H.264 ou H.265, avec le son).
- Affiche en haut de la mosaïque le nombre d'activités des 2 derniers jours et les 10 dernières alertes en vidéo.
- Signale les alertes non vues. Lire une alerte la marque comme vue, aussi dans Frigate.
- Trie les événements et les alertes par caméra, par objet et par jour.
- Montre les événements récents d'une caméra quand on l'ouvre, et lit leur enregistrement.
- Annonce une nouvelle alerte par un bandeau, quand l'application est ouverte.
- Permet de mettre des caméras en premier, ou de les masquer sur cette télévision.
- Remonte le temps sur une caméra, dans les enregistrements de Frigate, avec une frise des alertes de la journée.
- Lit les enregistrements au ralenti ou jusqu'à 8 fois plus vite.
- Garde une vidéo dans la page « Exporter » de Frigate, à l'abri de l'effacement automatique, et la relit.
- Agrandit une partie de l'image, en direct ou dans les enregistrements.
- Fait défiler les caméras en plein écran, avec une durée au choix.
- S'ouvre sur la mosaïque, la multi-vue, la ronde ou une caméra.
- Montre deux ou quatre caméras en direct ensemble.
- Montre les dernières alertes sur l'écran d'accueil d'Android TV (pas sur celui de Google TV).
- Se met à jour depuis l'application.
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
| Mosaïque | Haut depuis la première ligne | Dernières alertes, puis boutons « Alertes » (affiche ou masque leur bande), « Événements », « Multi-vue » et « Réglages » |
| Alertes | OK | Lire l'enregistrement |
| Bandeau d'une nouvelle alerte | OK, retour | Ouvrir la caméra, fermer le bandeau |
| Plein écran | Gauche, droite | Caméra précédente, suivante |
| Plein écran | Bas | Aller dans les événements de la caméra |
| Plein écran | OK, haut | Options : revoir, zoom, ronde, son, qualité |
| Plein écran | Retour | Revenir à la mosaïque |
| Événements | Gauche, droite | Événement plus récent, plus ancien |
| Événements | OK | Lire l'enregistrement |
| Options, événements | Retour | Revenir au direct |
| Enregistrement | Gauche, droite | Reculer, avancer de 5 secondes |
| Revoir | Gauche, droite | Reculer, avancer de 30 secondes ; plus vite en maintenant la touche |
| Revoir | Bas, haut | Alerte précédente, suivante |
| Multi-vue | Flèches, OK | Choisir une caméra ou une autre page, l'ouvrir en plein écran |
| Enregistrement, revoir | OK | Pause |
| Enregistrement, revoir | OK maintenu, ou menu | Options : vitesse, garder, zoom, son |
| Zoom | Flèches, OK, retour | Déplacer l'image, changer l'agrandissement (2 à 4 fois), quitter |
| Enregistrement | Haut | Son |

## Réglages

- **Alertes en direct :** un bandeau s'affiche quand Frigate TV est ouvert. L'application interroge Frigate toutes les
  5 secondes. On peut écarter des caméras, des objets et des heures, et ajouter un signal sonore.
- **Caméras affichées :** normale, en premier ou masquée. Rien ne change dans Frigate.

Frigate TV n'utilise pas de service d'accessibilité : Google Play Protect bloque les applications téléchargées hors
du Play Store qui en déclarent un. Il ne peut donc pas réagir à une touche de la télécommande, ni afficher quelque chose
par-dessus les autres applications.

## Côté Frigate

- **Port 5000.** L'application utilise l'accès sans connexion de Frigate. Ce port doit être publié sur le
  réseau local, par exemple avec `- "5000:5000"` dans `docker-compose.yml`. Il donne un accès complet à
  Frigate sans mot de passe : ne l'ouvrez jamais sur Internet.
- **go2rtc.** Le direct demande que la caméra soit déclarée dans `go2rtc.streams`. Sinon, le plein écran
  affiche des images fixes, environ deux par seconde.
- **Plusieurs qualités.** Déclarez-les dans `live.streams` de la caméra pour les choisir dans les options.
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

Pour publier une version, augmentez `versionCode` et `versionName`, puis remplacez `tv.apk` et `version.json` sur
la branche `apk` : c'est là que l'application cherche ses mises à jour.

`tools/mock_frigate.py` simule un serveur Frigate pour essayer l'application sans caméras.

Pour refaire les captures de cette page après un changement d'écran (il faut Python et Pillow) :

```sh
python3 tools/demo_scenes.py /tmp/scenes
SCENES=/tmp/scenes SCREENS="$PWD/docs/captures" ./gradlew :app:testDebugUnitTest --tests '*ReadmeScreens'
```
