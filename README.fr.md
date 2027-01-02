<img src="docs/icon.svg" alt="" width="96">

# frigateToTv

[English](README.md) · **Français**

Application Android TV pour voir les caméras de [Frigate](https://github.com/blakeblackshear/frigate)
sur une télévision du réseau local. Pas de limite sur le nombre de caméras.

Projet indépendant, sans lien avec Frigate, Inc.

[Visite guidée](#visite-guidée) · [Installer](#installer-lapk-sur-la-télévision) · [Télécommande](#utiliser-la-télécommande) · [En cas de problème](#en-cas-de-problème)

![La mosaïque : les dernières alertes en haut, les caméras en dessous](docs/captures/fr/mosaique.jpg)

L'application existe en français, en anglais, en allemand, en espagnol, en italien et en néerlandais. Elle suit la langue de la télévision, et les réglages permettent d'en
choisir une autre.

*Les caméras de cette page sont fictives : leurs images viennent de photos libres
([crédits](docs/captures/CREDITS.md)), affichées par les vrais écrans de l'application.*

## Visite guidée

### La mosaïque

C'est l'écran de départ, montré ci-dessus. Les flèches choisissent une caméra et OK l'ouvre en plein écran. En haut, l'application
compte les activités des 2 derniers jours et montre les 10 dernières alertes. Celles que vous n'avez pas encore
regardées portent la mention « Nouveau ».

### Le menu à gauche

![Le menu ouvert par-dessus la mosaïque](docs/captures/fr/menu.jpg)

À gauche de la mosaïque, une fine colonne d'icônes reste toujours visible. La flèche gauche, depuis la première caméra d'une
ligne, l'ouvre avec les noms. Droite ou Retour le referment, et vous revenez à la caméra où vous étiez.

Le menu mène aux événements, au résumé de la journée, à la multi-vue, à la ronde, à l'état du système et aux réglages.
« Masquer les alertes » retire la bande du haut, pour laisser plus de place aux caméras. Deux boutons dorés
n'apparaissent qu'en cas de besoin :

- « 3 nouvelles alertes » lit à la suite toutes les alertes non vues de ces 2 jours, en commençant par la plus ancienne ;
- « Mettre à jour » annonce une nouvelle version de l'application.

### Une caméra en plein écran

![La caméra Jardin en direct, avec ses boutons et ses événements récents](docs/captures/fr/camera.jpg)

Gauche et droite passent d'une caméra à l'autre. OK ouvre les boutons : revoir, marquer, zoom, ronde, son et commandes. Bas mène
aux événements récents de cette caméra, et OK lit leur enregistrement.

*Marquer* garde ce qui se passe maintenant : Frigate crée une alerte qui commence quelques secondes plus tôt et dure
60 secondes. Vous la retrouvez parmi les alertes sous le nom « Moment marqué », et Frigate la conserve aussi longtemps que
les autres. Pour la garder pour de bon, ouvrez-la, maintenez OK et choisissez *Garder*.

*Commandes* coupe ou remet en marche la détection ou l'enregistrement de cette caméra. Cela change Frigate lui-même, pour
tout le monde. Tant que quelque chose est coupé, la vignette de la caméra le signale dans la mosaïque.

### Une alerte arrive

![Un bandeau annonce une personne au portail](docs/captures/fr/alerte.jpg)

Quand l'application est ouverte, un bandeau annonce la nouvelle alerte. OK ouvre la caméra, Retour ferme le bandeau.
Pendant la ronde des caméras, il n'y a ni bandeau ni son.

L'alerte peut aussi ouvrir sa caméra toute seule : choisissez pour combien de temps dans Réglages > Alertes en direct > Ouvrir
la caméra en plein écran. L'écran précédent revient ensuite. Une flèche ou OK garde la caméra, Retour la quitte tout de suite.
Si vous venez d'utiliser la télécommande, ou si vous regardez un enregistrement, seul le bandeau s'affiche.

### Revoir ce qui s'est passé

![La caméra Entrée en différé, avec la frise de la journée et les options](docs/captures/fr/revoir.jpg)

« Revoir » remonte le temps dans les enregistrements. Les heures défilent sous
l'heure de la lecture, avec le mouvement en barres et les alertes en jaune, et la ligne du dessous montre la journée
entière.

![La frise en différé, avec une petite image d'aperçu au-dessus](docs/captures/fr/frise.jpg)

Gauche et droite avancent le long de la frise, avec un aperçu de ce que la caméra a vu. Maintenez la touche pour aller
plus vite : la frise montre alors 4 heures au lieu d'une. Bas et haut passent d'une alerte à l'autre. Maintenez OK pour
changer la vitesse, garder la vidéo dans Frigate, zoomer ou couper le son.

### Tous les événements

![Les événements de toutes les caméras, avec les filtres](docs/captures/fr/evenements.jpg)

Les filtres choisissent la caméra, l'objet et le jour. Le premier passe des événements aux alertes, aux alertes
non vues ou aux vidéos gardées.

### Résumé de la journée

![Les alertes d'une journée, par caméra et par heure, avec les images de l'heure choisie](docs/captures/fr/resume.jpg)

*Résumé de la journée*, dans le menu ou dans *Événements*, compte les alertes de chaque caméra, heure par heure : plus la case est
claire, plus il y en a eu. Haut et bas changent de caméra, gauche et droite vont d'une heure à l'autre, et les images
s'affichent en dessous. OK y mène, puis OK lit l'enregistrement. Le bouton en haut à droite change de jour, jusqu'à
14 jours en arrière.

### Plusieurs caméras ensemble

![Neuf caméras en direct sur le même écran](docs/captures/fr/multi-vue.jpg)

La multi-vue montre 2, 4, 6 ou 9 caméras en direct, au choix dans Réglages > Caméras en direct ensemble. Les autres sont
sur les pages suivantes.

### Ranger et masquer les caméras

![La liste des caméras, avec une caméra en cours de déplacement et une caméra masquée](docs/captures/fr/cameras.jpg)

Dans Réglages > Ordre et affichage des caméras, OK prend une caméra, haut et bas la déplacent, et OK la pose. Gauche et
droite la masquent sur cette télévision ou l'affichent à nouveau. L'ordre vaut pour la mosaïque, la multi-vue, le plein
écran et la ronde.

### Vérifier le système

![L'état du système, avec une caméra hors ligne, le disque des enregistrements et la charge de Frigate](docs/captures/fr/etat-systeme.jpg)

*État du système*, dans le menu ou dans les réglages, montre les caméras hors ligne, la place qui reste pour les enregistrements et la charge du serveur
Frigate. OK sur une caméra l'ouvre. *Redémarrer Frigate*, en haut à droite, demande d'abord une confirmation : le direct et
l'enregistrement s'arrêtent pendant environ une minute.

### Protéger l'application par un code PIN

![L'écran du code PIN, avec son clavier](docs/captures/fr/code-pin.jpg)

Le code est facultatif : créez-le dans Réglages > Code PIN. L'application le demande ensuite à chaque ouverture, avant de
montrer une image. Saisissez-le avec les flèches et OK, ou avec les touches de chiffres de la télécommande.

## Ce qu'elle fait

- Lit la liste des caméras dans Frigate, dans l'ordre choisi dans Frigate.
- Les affiche en mosaïque défilante. Chaque vignette visible se met à jour environ une fois par seconde.
- Ouvre une caméra en plein écran avec le direct (H.264 ou H.265, avec le son).
- Résume une journée : les alertes par caméra et par heure, avec leurs images.
- Affiche en haut de la mosaïque le nombre d'activités des 2 derniers jours et les 10 dernières alertes en vidéo.
- Signale les alertes non vues. Lire une alerte la marque comme vue, aussi dans Frigate.
- Lit à la suite toutes les alertes non vues des 2 derniers jours.
- Trie les événements et les alertes par caméra, par objet et par jour.
- Montre les événements récents d'une caméra quand on l'ouvre, et lit leur enregistrement.
- Annonce une nouvelle alerte par un bandeau, quand l'application est ouverte, ou ouvre la caméra en plein écran un moment.
- Montre l'état du système : caméras hors ligne, place sur le disque et charge de Frigate.
- Coupe ou remet en marche la détection ou l'enregistrement d'une caméra, marque ce qui se passe maintenant, et redémarre Frigate.
- Permet de ranger les caméras dans l'ordre voulu, ou de les masquer sur cette télévision.
- Remonte le temps sur une caméra, dans les enregistrements de Frigate, avec une frise qui défile, les alertes, le mouvement et un aperçu en avançant.
- Lit les enregistrements au ralenti ou jusqu'à 8 fois plus vite.
- Garde une vidéo dans la page « Exporter » de Frigate, à l'abri de l'effacement automatique, et la relit.
- Agrandit une partie de l'image, en direct ou dans les enregistrements.
- Fait défiler les caméras en plein écran, avec une durée au choix.
- S'ouvre sur la mosaïque, la multi-vue, la ronde ou une caméra.
- Montre jusqu'à neuf caméras en direct ensemble.
- Montre les dernières alertes sur l'écran d'accueil d'Android TV (pas sur celui de Google TV).
- Peut demander un code PIN à l'ouverture.
- Se met à jour depuis l'application, et liste les nouveautés, en anglais, de chaque version que vous avez manquée.
- Montre des images fixes si le direct n'est pas disponible, et se reconnecte seule.

La mosaïque utilise des images, pas de la vidéo : une télévision ne sait décoder que quelques vidéos à la
fois. C'est ce qui permet d'afficher autant de caméras que vous voulez.

## Installer l'APK sur la télévision

Il faut Android TV 6 ou plus récent. Télécharger la dernière version :
[tv.apk](https://github.com/PHILMOS/frigateToTv/raw/apk/tv.apk).

Le plus simple, avec l'application *Downloader* du Play Store de la télévision : saisissez l'adresse
`github.com/philmos/frigatetotv/raw/apk/tv.apk`, puis autorisez Downloader à installer des applications inconnues.

Avec une clé USB :

1. Copiez l'APK sur une clé USB, ou envoyez-le avec une application comme *Send Files to TV*.
2. Sur la télévision, ouvrez-le avec un gestionnaire de fichiers.
3. Autorisez ce gestionnaire de fichiers à installer des applications inconnues quand la télévision le demande.

Avec un ordinateur et `adb` : activez le débogage réseau dans les options pour les développeurs de la
télévision, puis lancez `adb connect ADRESSE_DE_LA_TV` et `adb install FrigateTV.apk`.

Au premier lancement, l'application demande l'adresse de Frigate. Saisissez l'adresse IP du serveur, par exemple
`192.168.1.10`, puis choisissez « Se connecter ». Sans précision, l'application utilise le port 5000.

Le nom d'utilisateur et le mot de passe sont facultatifs. Si votre Frigate les demande, saisissez-les sur le même écran :
l'application utilise alors le port 8971. Voir [Frigate avec un mot de passe](#frigate-avec-un-mot-de-passe).

![L'écran de connexion, avec l'adresse, puis le nom d'utilisateur et le mot de passe facultatifs](docs/captures/fr/connexion.jpg)

## Utiliser la télécommande

| Écran | Touche | Effet |
| --- | --- | --- |
| Adresse | OK | Se connecter |
| Mosaïque | Flèches | Choisir une caméra, défiler |
| Mosaïque | OK | Ouvrir la caméra en plein écran |
| Mosaïque | Haut depuis la première ligne | Dernières alertes |
| Mosaïque, alertes | Gauche depuis la première image | Ouvrir le menu |
| Menu | Haut, bas, OK | Choisir, ouvrir. Haut depuis le premier bouton mène au dernier, « Réglages » |
| Menu | Droite, retour | Fermer le menu |
| Alertes | OK | Lire l'enregistrement |
| Bandeau d'une nouvelle alerte | OK, retour | Ouvrir la caméra, fermer le bandeau |
| Caméra ouverte par une alerte | Flèches ou OK, retour | Rester sur la caméra, revenir à l'écran précédent |
| Plein écran | Gauche, droite | Caméra précédente, suivante |
| Plein écran | Bas | Aller dans les événements de la caméra |
| Plein écran | OK, haut | Options : revoir, marquer, zoom, ronde, son, qualité, commandes |
| Plein écran | Retour | Revenir à la mosaïque |
| Événements | Gauche, droite | Événement plus récent, plus ancien |
| Événements | OK | Lire l'enregistrement |
| Résumé de la journée | Flèches | Choisir une caméra, une heure |
| Résumé de la journée | OK | Aller aux images, puis lire l'enregistrement |
| Résumé de la journée | Retour | Revenir des images au tableau, puis aux événements |
| Options, événements | Retour | Revenir au direct |
| Enregistrement | Gauche, droite | Reculer, avancer de 5 secondes |
| Revoir | Gauche, droite | Reculer, avancer de 30 secondes ; plus vite en maintenant la touche |
| Revoir | Bas, haut | Alerte précédente, suivante |
| Multi-vue | Flèches, OK | Choisir une caméra ou une autre page, l'ouvrir en plein écran |
| Enregistrement, revoir | OK | Pause |
| Enregistrement, revoir | OK maintenu, ou menu | Options : vitesse, garder, zoom, son |
| Code PIN | Flèches et OK, ou touches de chiffres | Saisir le code |
| Zoom | Flèches, OK, retour | Déplacer l'image, changer l'agrandissement (2 à 4 fois), quitter |
| Enregistrement | Haut | Son |
| Alertes non vues à la suite | Bas, haut | Alerte précédente, suivante ; le son est dans les options |

## Réglages

- **Alertes en direct :** un bandeau s'affiche quand Frigate TV est ouvert. L'application interroge Frigate toutes les
  5 secondes. On peut écarter des caméras, des objets et des heures, et ajouter un signal sonore. L'alerte peut aussi
  ouvrir sa caméra en plein écran pendant 15, 30 ou 60 secondes : c'est désactivé au départ.
- **Ordre et affichage des caméras :** rangez les caméras, ou masquez-en. Rien ne change dans Frigate.
- **Code PIN :** aucun au départ. Avec un code, l'application demande ses 4 chiffres à chaque ouverture, avant de
  montrer une image. Les alertes disparaissent de l'accueil de la télévision, que tout le monde peut voir. Le code ne
  protège que cette application : si le port 5000 est publié, Frigate reste ouvert sur votre réseau.
- **Serveur Frigate :** l'adresse et, si Frigate les demande, le nom d'utilisateur et le mot de passe.
- **État du système :** les caméras, le disque et la charge de Frigate, mis à jour toutes les 15 secondes. Les caméras
  masquées sur cette télévision n'y sont pas.
- **Langue :** celle de la télévision, ou l'une des six langues de l'application. Sur une télévision dans une autre langue,
  l'application est en anglais.

Frigate TV n'utilise pas de service d'accessibilité : Google Play Protect bloque les applications téléchargées hors
du Play Store qui en déclarent un. Il ne peut donc pas réagir à une touche de la télécommande, ni afficher quelque chose
par-dessus les autres applications.

## Côté Frigate

- **Port 8971, avec un mot de passe, ou port 5000, sans mot de passe.** Celui que vous utilisez doit être publié sur le
  réseau local, par exemple avec `- "8971:8971"` ou `- "5000:5000"` dans `docker-compose.yml`. Le port 5000 donne un
  accès complet à Frigate sans mot de passe : ne l'ouvrez jamais sur Internet.
- **go2rtc.** Le direct demande que la caméra soit déclarée dans `go2rtc.streams`. Sinon, le plein écran
  affiche des images fixes, environ deux par seconde.
- **Plusieurs qualités.** Déclarez-les dans `live.streams` de la caméra pour les choisir dans les options.
- **Événements et alertes.** L'application lit ceux de Frigate (0.14 ou plus récent). La vidéo demande que
  l'enregistrement soit activé dans Frigate (`record`). Sinon, l'image de l'événement s'affiche.
  « Activités » compte les alertes et les détections de la page *Review* de Frigate sur 48 heures.
- Les caméras désactivées ou masquées du tableau de bord de Frigate n'apparaissent pas.

### Frigate avec un mot de passe

1. Ouvrez Réglages > Serveur Frigate, ou le premier écran de l'application.
2. Saisissez l'adresse, puis le nom et le mot de passe d'un utilisateur de Frigate. Un compte *viewer* suffit pour
   regarder les caméras, et convient mieux à une télévision que tout le monde utilise.
   *Marquer*, *Commandes* et *Redémarrer Frigate* demandent un compte *admin*.
3. La première fois, l'application montre l'empreinte du certificat de Frigate et vous demande de l'accepter. Frigate
   crée lui-même ce certificat : aucune télévision ne le connaît d'avance. L'application n'accepte ensuite que
   celui-là, et votre mot de passe n'est envoyé qu'après votre accord.

Si rien d'autre n'utilise le port 5000, vous pouvez cesser de le publier : Frigate demande alors un mot de passe à tous.

Le mot de passe reste sur la télévision, chiffré quand elle le permet, et n'entre pas dans les sauvegardes. Le
certificat de Frigate demande Android 10 ou plus récent. Si vous avez désactivé TLS dans Frigate, saisissez
`http://192.168.1.10:8971` : le mot de passe circule alors en clair sur votre réseau.

## En cas de problème

Cherchez le message affiché par la télévision. Les réglages de Frigate cités ici se font dans sa configuration ;
redémarrez Frigate après les avoir changés.

### Connexion à Frigate

| Problème | Que faire |
| --- | --- |
| « Rien ne répond à… » | Vérifiez que Frigate est démarré, que la télévision est sur le même réseau que lui (pas sur un Wi-Fi invité), et que le port 5000, ou 8971 avec un mot de passe, est publié dans `docker-compose.yml`. Depuis un téléphone sur le même Wi-Fi, ouvrez `http://ADRESSE:5000` ou `https://ADRESSE:8971` : si rien ne s'affiche, le problème vient de Frigate ou du réseau. |
| L'application marchait, et ne trouve plus Frigate | L'adresse IP du serveur a sans doute changé. Corrigez-la dans Réglages > Serveur Frigate, et réservez une adresse fixe au serveur dans votre box. |
| « Frigate demande une connexion à cette adresse » | Saisissez le nom et le mot de passe d'un utilisateur de Frigate dans Réglages > Serveur Frigate. |
| « Frigate a refusé la connexion » | Vérifiez le nom et le mot de passe en vous connectant à Frigate depuis un téléphone. Après plusieurs échecs, attendez une minute : Frigate peut bloquer les essais un moment. |
| « Le certificat de Frigate est nouveau ou a changé » | C'est normal après une réinstallation ou une mise à jour de Frigate. Ouvrez Réglages > Serveur Frigate, choisissez « Se connecter » et acceptez le nouveau. Si vous n'avez rien changé dans Frigate, vérifiez d'abord quel appareil a cette adresse. |
| « Pas de connexion sécurisée à cette adresse » | TLS est désactivé dans Frigate : saisissez l'adresse avec `http://` devant, comme l'indique le message. Avant Android 10, la télévision ne peut pas ouvrir la connexion sécurisée de Frigate. |
| « … répond par une erreur. Frigate est peut-être en train de démarrer » | Attendez une minute : l'application réessaie seule. Si le message reste, regardez les journaux de Frigate. |
| « … répond, mais ce n'est pas l'API de Frigate » | Un autre appareil ou un autre service répond à cette adresse. Vérifiez l'adresse IP et le port. |
| « Cette adresse n'est pas valide » | Saisissez seulement l'adresse, sans espace, par exemple `192.168.1.10`. |

### Caméras et direct

| Problème | Que faire |
| --- | --- |
| Une caméra manque | Regardez si elle est masquée dans Réglages > Ordre et affichage des caméras. Sinon, vérifiez dans Frigate qu'elle est activée et présente sur son tableau de bord. |
| « Hors ligne » sur une vignette | Frigate ne reçoit plus d'image de cette caméra. Vérifiez son alimentation, son réseau et son adresse dans Frigate. |
| Le disque des enregistrements est presque plein dans « État du système » | C'est normal : Frigate efface les plus anciens quand la place manque. Pour en utiliser moins, réduisez les durées de conservation dans Frigate. |
| « Frigate n'a pas donné son état » | Frigate démarre peut-être, ou il est occupé : l'application redemande toutes les 15 secondes. |
| « Images, caméra absente de go2rtc » | Déclarez la caméra dans `go2rtc.streams`, avec le même nom que dans Frigate. Si les noms diffèrent, reliez-les avec `live.streams`. |
| « Images, direct indisponible » | L'application réessaie seule. Si cela dure, ouvrez la caméra dans Frigate : si le direct n'y marche pas non plus, corrigez le flux dans go2rtc. S'il y marche, choisissez une autre qualité, ou réglez la caméra en H.264 sans mode « Smart » ni « + ». |
| Le direct saccade ou met longtemps à démarrer | Choisissez une qualité plus légère dans les options, ou reliez la télévision par câble. Dans la caméra, réglez l'intervalle entre images clés (*I-frame*) sur le nombre d'images par seconde. |
| Pas de son | Le son est coupé au départ : activez-le dans les options. S'il manque encore, la caméra n'envoie peut-être pas de son en AAC : ajoutez `#video=copy#audio=aac` à une source `ffmpeg:` dans go2rtc. |
| « Détection coupée » ou « Enregistrement coupé » sur une vignette | Quelqu'un l'a coupé, ici ou dans Frigate, ou la configuration ne l'active pas. Ouvrez la caméra, puis *Commandes*. |
| « Frigate n'a pas confirmé le changement », ou « n'a pas accepté de redémarrer » | Si l'application se connecte avec un utilisateur de Frigate, prenez un compte *admin*. |
| Une commande est revenue comme avant après un redémarrage | Avant la version 0.18, Frigate reprend sa configuration à chaque démarrage. |
| Frigate ne revient pas après « Redémarrer Frigate » | C'est à Docker de le relancer : ajoutez `restart: unless-stopped` dans `docker-compose.yml`, puis lancez `docker compose up -d` sur le serveur. |
| En multi-vue, certaines caméras montrent des images fixes | La télévision ne peut pas lire autant de vidéos à la fois. Affichez moins de caméras dans Réglages > Caméras en direct ensemble, et déclarez un flux léger dans `live.streams`. |

### Événements, alertes et enregistrements

| Problème | Que faire |
| --- | --- |
| « Image seule, sans enregistrement vidéo » | Frigate n'a pas gardé de vidéo pour cet événement. Activez `record` pour cette caméra. |
| « Enregistrement indisponible » | L'événement est peut-être trop récent : réessayez une minute plus tard. S'il est ancien, Frigate l'a peut-être déjà effacé. Vérifiez aussi que la vidéo se lit dans Frigate. |
| « Rien d'enregistré à cette heure » | Frigate n'enregistrait pas à ce moment-là, ou a effacé l'enregistrement. Pour tout revoir, réglez Frigate sur un enregistrement continu, et augmentez la durée de conservation si le disque le permet. |
| Pas d'aperçu ou pas de barres de mouvement dans « Revoir » | Frigate n'en a pas pour cette heure : l'enregistrement était coupé, ou les données ont été effacées. « Revoir » marche quand même. |
| « Événements indisponibles » | Vérifiez que Frigate est en version 0.14 ou plus récente, et qu'il répond. |
| « Aucune alerte ce jour-là » dans le résumé de la journée, ou des passages manquent | Le résumé compte les *alertes* de Frigate, pas les simples *détections*. Choisissez dans Frigate ce qui donne une alerte, avec `review.alerts.labels`. Les alertes sont effacées avec leurs enregistrements. |
| Un moment marqué n'a pas de vidéo, ou n'apparaît pas dans les alertes | L'enregistrement et les alertes doivent être activés pour cette caméra dans Frigate (`record`, `review.alerts`). Attendez la fin des 60 secondes. |
| Code PIN oublié | Dans les paramètres de la télévision, effacez les données de Frigate TV. L'adresse et les réglages seront à refaire. |
| La caméra ne s'ouvre pas lors d'une alerte | Activez-le dans Réglages > Alertes en direct > Ouvrir la caméra en plein écran. Elle s'ouvre depuis la mosaïque, la multi-vue ou une autre caméra, mais pas pendant la ronde, un enregistrement ou dans les réglages, ni dans les 5 secondes après un appui sur la télécommande. |
| Aucun bandeau d'alerte | Le bandeau ne s'affiche que si Frigate TV est ouvert, et pas pendant la ronde des caméras. Vérifiez dans Réglages > Alertes en direct les caméras, les objets et les heures de silence. Vérifiez aussi que Frigate a créé une *alerte* et non une simple *détection*. |
| Une alerte vue sur la télévision reste « non vue » ailleurs | Depuis Frigate 0.16, chaque utilisateur a sa propre liste. Sans mot de passe, la télévision a la sienne. Pour partager la vôtre, connectez-la avec votre utilisateur Frigate. |
| « Frigate n'a pas pu garder cette vidéo » | Il n'y a plus d'enregistrement à cette heure, ou Frigate ne répond pas. Vérifiez l'espace libre sur son disque. |
| Une vidéo gardée reste « En cours » | Frigate la prépare. Attendez, puis rouvrez Événements > Vidéos gardées. |
| La lecture saccade en × 4 ou × 8 | La télévision ne suit pas. Revenez à × 2, ou enregistrez dans Frigate un flux plus léger. |
| Pas de son en accéléré | C'est voulu au-dessus de × 2. |

### Installation et mise à jour

| Problème | Que faire |
| --- | --- |
| Google Play Protect bloque l'installation | Les versions 1.2 et 1.3 déclaraient un accès que Google refuse. Installez la version 1.4 ou une plus récente, qui n'en a plus besoin. |
| La télévision refuse les applications inconnues | Dans ses paramètres, autorisez les sources inconnues pour l'application qui ouvre l'APK, ou pour Frigate TV si vous mettez à jour depuis ses réglages. |
| « GitHub ne répond pas » | La mise à jour demande Internet. Vérifiez la connexion de la télévision, puis réessayez. |
| « L'installation a échoué », ou un conflit avec la version installée | Réessayez, et libérez de la place sur la télévision s'il en manque. Si la version installée a été compilée avec une autre clé, désinstallez-la d'abord : l'adresse et les réglages seront à refaire. |
| L'application n'est pas dans la bonne langue | Ouvrez Réglages, la dernière icône du menu à gauche de la mosaïque, puis la ligne qui contient *Language*. Réglages s'appelle *Settings* en anglais, *Einstellungen* en allemand, *Ajustes* en espagnol, *Impostazioni* en italien et *Instellingen* en néerlandais. |
| Une traduction sonne mal | L'allemand, l'espagnol, l'italien et le néerlandais n'ont pas encore été relus par des personnes dont c'est la langue. [Ouvrez un ticket](https://github.com/PHILMOS/frigateToTv/issues) avec l'écran et le texte que vous proposez. |
| Une nouvelle version n'est pas proposée | L'application cherche toutes les 6 heures. Ouvrez Réglages > Version pour chercher tout de suite. |

### Ce que l'application ne peut pas faire

| Limite | À la place |
| --- | --- |
| Pas d'alerte par-dessus une autre application | Activez Réglages > Alertes en direct > Alertes sur l'accueil de la TV, ou laissez Frigate TV ouvert. |
| Pas de ligne d'alertes sur l'accueil avec un code PIN | C'est voulu : l'accueil se voit sans le code. |
| Pas de ligne d'alertes sur l'accueil de Google TV | Google TV n'affiche pas ces lignes : ouvrez l'application. Sur Android TV, vérifiez que la chaîne « Alertes Frigate » est activée dans la personnalisation de l'écran d'accueil. |
| Pas de touche de télécommande dédiée | Une application comme *Button Mapper* peut associer une touche à Frigate TV. |

### Le problème continue

[Ouvrez une demande](https://github.com/PHILMOS/frigateToTv/issues) avec le message exact, la version de Frigate TV
(Réglages > Version), la version de Frigate et le modèle de la télévision. Cette page est publique : n'y mettez ni mot de
passe, ni image de vos caméras.

## Compiler

Il faut un JDK 17 ou plus récent et le SDK Android 35.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:assembleRelease
```

L'APK est dans `app/build/outputs/apk/release/`. Sans `keystore.properties`, il est signé avec la clé de
débogage de votre ordinateur. Android refuse une mise à jour signée avec une autre clé que la version installée.

Pour publier une version, augmentez `versionCode` et `versionName`, puis remplacez `tv.apk` et `version.json` sur
la branche `apk` : c'est là que l'application cherche ses mises à jour. Dans `version.json`, écrivez `notes` en anglais et
placez la version précédente en haut de `history` : l'application les montre avant la mise à jour.

`tools/mock_frigate.py` simule un serveur Frigate pour essayer l'application sans caméras.

Pour refaire les captures de cette page après un changement d'écran (il faut Python, NumPy et OpenCV) :

```sh
python3 tools/demo_scenes.py /tmp/scenes
SCENES=/tmp/scenes SCREENS="$PWD/docs/captures" ./gradlew :app:testDebugUnitTest --rerun --tests '*ReadmeScreens'
```

## Licence

[MIT](LICENSE)
