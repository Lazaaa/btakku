# BT Akku

Kezdőképernyő-widget, ami kiírja az összes csatlakoztatott Bluetooth-eszköz akkuszintjét.
Ha egy eszköz nem közli a töltöttségét, ezt írja ki: „Nem ad információt”.

## Build
GitHub repóba feltöltve a `.github/workflows/build.yml` minden push után lefut.
Az APK az Actions futás oldalán, a „BtAkku-apk” artifactban található.

## Használat
1. Telepítsd az APK-t, nyisd meg egyszer, és add meg a Bluetooth-engedélyt („Közeli eszközök”).
2. Kezdőképernyő → hosszan nyomva → Widgetek → BT Akku → „Bluetooth akkuk”.
3. A widget frissül csatlakozáskor/leválasztáskor, 30 percenként, és ha rákoppintasz.
