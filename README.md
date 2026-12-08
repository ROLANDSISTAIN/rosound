# RoSound

Lecteur de musique Android, sans publicité, avec paroles synchronisées (LRCLIB).

- APK : `apk/RoSound.apk` (version 2.12)
- Construction : `sh build.sh` (JDK + outils Android : aapt, dalvik-exchange, zipalign, apksigner)
- La clé de signature `rosound.keystore` n'est volontairement PAS dans ce dépôt. Elle est conservée à part ;
  sans elle, une APK construite ici ne pourra pas mettre à jour une installation existante.
