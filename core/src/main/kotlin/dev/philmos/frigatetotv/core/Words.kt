package dev.philmos.frigatetotv.core

/** Les mots d'une langue pour les événements : objets, dates et durées. */
internal class Words(
    val alert: String,
    val today: String,
    val yesterday: String,
    /** `%s` est la durée. */
    val ago: String,
    /** Un jour de l'année. */
    val date: String,
    /** Une date complète. En anglais, l'ordre jour-mois serait ambigu. */
    val fullDate: String,
    /** Abréviation d'heure, dans une durée. */
    val hour: String,
    /** Les noms que Frigate donne aux objets et aux sons. En anglais, ils conviennent déjà. */
    val labels: Map<String, String> = emptyMap(),
)

internal val FRENCH_WORDS = Words(
    "Alerte", "Aujourd'hui", "Hier", "il y a %s", "EEE d MMM", "dd/MM/yyyy", "h",
    mapOf(
        "person" to "Personne", "face" to "Visage", "bicycle" to "Vélo", "car" to "Voiture",
        "motorcycle" to "Moto", "bus" to "Bus", "truck" to "Camion", "train" to "Train",
        "boat" to "Bateau", "license_plate" to "Plaque", "package" to "Colis", "bird" to "Oiseau",
        "cat" to "Chat", "dog" to "Chien", "horse" to "Cheval", "sheep" to "Mouton",
        "cow" to "Vache", "bear" to "Ours", "deer" to "Cerf", "fox" to "Renard",
        "rabbit" to "Lapin", "squirrel" to "Écureuil", "raccoon" to "Raton laveur", "bark" to "Aboiement",
        "speech" to "Voix", "scream" to "Cri", "yell" to "Cri", "fire_alarm" to "Alarme incendie",
        "marked_moment" to "Moment marqué",
    ),
)

internal val ENGLISH_WORDS = Words(
    "Alert", "Today", "Yesterday", "%s ago", "EEE d MMM", "yyyy-MM-dd", "h",
)

internal val GERMAN_WORDS = Words(
    "Alarm", "Heute", "Gestern", "vor %s", "EEE d. MMM", "dd.MM.yyyy", "h",
    mapOf(
        "person" to "Person", "face" to "Gesicht", "bicycle" to "Fahrrad", "car" to "Auto",
        "motorcycle" to "Motorrad", "bus" to "Bus", "truck" to "Lkw", "train" to "Zug",
        "boat" to "Boot", "license_plate" to "Kennzeichen", "package" to "Paket", "bird" to "Vogel",
        "cat" to "Katze", "dog" to "Hund", "horse" to "Pferd", "sheep" to "Schaf",
        "cow" to "Kuh", "bear" to "Bär", "deer" to "Hirsch", "fox" to "Fuchs",
        "rabbit" to "Kaninchen", "squirrel" to "Eichhörnchen", "raccoon" to "Waschbär", "bark" to "Bellen",
        "speech" to "Stimme", "scream" to "Schrei", "yell" to "Schrei", "fire_alarm" to "Feueralarm",
        "marked_moment" to "Markierter Moment",
    ),
)

internal val SPANISH_WORDS = Words(
    "Alerta", "Hoy", "Ayer", "hace %s", "EEE d MMM", "dd/MM/yyyy", "h",
    mapOf(
        "person" to "Persona", "face" to "Cara", "bicycle" to "Bicicleta", "car" to "Coche",
        "motorcycle" to "Moto", "bus" to "Autobús", "truck" to "Camión", "train" to "Tren",
        "boat" to "Barco", "license_plate" to "Matrícula", "package" to "Paquete", "bird" to "Pájaro",
        "cat" to "Gato", "dog" to "Perro", "horse" to "Caballo", "sheep" to "Oveja",
        "cow" to "Vaca", "bear" to "Oso", "deer" to "Ciervo", "fox" to "Zorro",
        "rabbit" to "Conejo", "squirrel" to "Ardilla", "raccoon" to "Mapache", "bark" to "Ladrido",
        "speech" to "Voz", "scream" to "Grito", "yell" to "Grito", "fire_alarm" to "Alarma de incendios",
        "marked_moment" to "Momento marcado",
    ),
)

internal val ITALIAN_WORDS = Words(
    "Avviso", "Oggi", "Ieri", "%s fa", "EEE d MMM", "dd/MM/yyyy", "h",
    mapOf(
        "person" to "Persona", "face" to "Volto", "bicycle" to "Bicicletta", "car" to "Auto",
        "motorcycle" to "Moto", "bus" to "Autobus", "truck" to "Camion", "train" to "Treno",
        "boat" to "Barca", "license_plate" to "Targa", "package" to "Pacco", "bird" to "Uccello",
        "cat" to "Gatto", "dog" to "Cane", "horse" to "Cavallo", "sheep" to "Pecora",
        "cow" to "Mucca", "bear" to "Orso", "deer" to "Cervo", "fox" to "Volpe",
        "rabbit" to "Coniglio", "squirrel" to "Scoiattolo", "raccoon" to "Procione", "bark" to "Abbaio",
        "speech" to "Voce", "scream" to "Urlo", "yell" to "Urlo", "fire_alarm" to "Allarme antincendio",
        "marked_moment" to "Momento segnato",
    ),
)

internal val DUTCH_WORDS = Words(
    "Melding", "Vandaag", "Gisteren", "%s geleden", "EEE d MMM", "dd-MM-yyyy", "u",
    mapOf(
        "person" to "Persoon", "face" to "Gezicht", "bicycle" to "Fiets", "car" to "Auto",
        "motorcycle" to "Motor", "bus" to "Bus", "truck" to "Vrachtwagen", "train" to "Trein",
        "boat" to "Boot", "license_plate" to "Kenteken", "package" to "Pakket", "bird" to "Vogel",
        "cat" to "Kat", "dog" to "Hond", "horse" to "Paard", "sheep" to "Schaap",
        "cow" to "Koe", "bear" to "Beer", "deer" to "Hert", "fox" to "Vos",
        "rabbit" to "Konijn", "squirrel" to "Eekhoorn", "raccoon" to "Wasbeer", "bark" to "Geblaf",
        "speech" to "Stem", "scream" to "Schreeuw", "yell" to "Schreeuw", "fire_alarm" to "Brandalarm",
        "marked_moment" to "Gemarkeerd moment",
    ),
)
