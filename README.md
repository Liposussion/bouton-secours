# Bouton secours

Application Android : un gros bouton rouge (widget plein écran, ou petit bouton 1x1 de la taille d'une appli) qui ouvre l'appel au 112, pensé pour qu'un enfant puisse appeler les secours.

## Fonctionnement

- Appui sur le widget : l'application Téléphone s'ouvre avec le 112 déjà composé. Il reste à appuyer sur le bouton vert : Android interdit à toute application de passer elle-même un appel d'urgence.
- Option : SMS immédiat aux proches choisis, puis un second SMS avec la position du téléphone (lien Google Maps), ou « position introuvable » après 45 s.
- Le bouton « Essayer le bouton » de l'écran de réglages ouvre le numéro sans envoyer de SMS.
- Aucune bibliothèque externe, aucune donnée envoyée ailleurs que par les SMS d'alerte.

## Installation

1. Releases du dépôt > dernière version > `bouton-secours-1.0.N.apk`, à ouvrir sur le téléphone.
2. Ouvrir « Bouton secours » : autoriser SMS et position, ajouter les proches, activer l'envoi, envoyer un SMS d'essai.
3. « Ajouter le grand bouton sur l'écran d'accueil », puis appui long sur le bouton > tirer les bords pour qu'il prenne tout l'écran. Ou « Ajouter le petit bouton (taille d'une appli) » : camion de pompiers sur une case, non redimensionnable.
4. Faire un essai réel du parcours jusqu'au clavier, sans appuyer sur le bouton vert.

## Build

GitHub Actions (`.github/workflows/android.yml`) à chaque push sur `main` : APK signé publié en release `v1.0.N`.
Secrets requis : `ANDROID_KEYSTORE_BASE64` (fichier de clé .p12 en base64) et `ANDROID_KEYSTORE_PASSWORD`. Facultatifs : `ANDROID_KEY_ALIAS` (lu dans le fichier sinon), `ANDROID_KEY_PASSWORD` (mot de passe du fichier sinon). Clé propre à cette appli, fichier rangé sur le NAS.
