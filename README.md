# Close Encounters: Android App

Source code of the Android study app used in:

> **Close Encounters: An Empirical Field-Study on Effects of Interventions Mitigating Phubbing Behavior**
> Luca-Maxim Meinhardt, Manuela Dragic, Ronja Lehle, Sophia Ppali, and Enrico Rukzio.
> CHI '27, May 10–14, 2027, Pittsburgh, PA, USA. https://doi.org/10.1145/3856830.3875721

The app detects when two study partners are together, logs their phone use during that time, and can show an overlay that makes them aware of it. The paper describes the study itself.

## How it works

1. **Detect encounters:** Both phones of a dyad broadcast and scan for a shared Bluetooth beacon ID. An encounter starts when the average estimated distance drops below 4 m.
2. **Log phone use:** During an encounter, the app records when the phone is unlocked and locked, and which apps are opened.
3. **Intervene:** In condition B, unlocking the phone during an encounter shows an awareness overlay. Condition A only logs.
4. **Survey:** After an encounter with phone use, a notification links to an online questionnaire.

Each phone starts in condition A or B and switches after a set number of days. Data is stored in Firebase Firestore.

## Setup

Requires Android Studio Giraffe (2022.3.1) or later, JDK 17, and a phone with Android 9 (API 28) or later.

1. Create a Firebase project with Firestore and register an Android app with the package name `com.example.bastudy`.
2. Download its `google-services.json` into `app/`. The build fails without this file.
3. Replace the survey links in `InternAttributes.kt` with your own.
4. Open the repository in Android Studio, sync Gradle, and run the app.

On first launch, enter the study settings: a four-digit group ID (the same on both phones of a dyad), the study duration, the day of the condition switch, and the starting condition. Then grant the requested permissions, register the participant, and tap **start study**. Turn Bluetooth off and on once, because broadcasting starts when Bluetooth is switched on.

## Code overview

The source is in `app/src/main/java/com/example/bastudy/`.

| File | Purpose |
|------|---------|
| `MainActivity.kt` | Starts the study, detects encounters, and uploads them |
| `BluetoothReceiver.kt` | Broadcasts the dyad's beacon |
| `ScreenUnlockReceiverStartModeA.kt`, `…B.kt` | Log phone use and trigger the overlay and surveys (starting in condition A or B) |
| `MyAccessibilityService.kt` | Records apps opened during an encounter |
| `Intervention.kt` | Displays the overlay |
| `InitActivity.kt`, `RegistrationActivity.kt` | Study settings and participant registration |
| `PermissionActivity*.kt` | Permission requests for each Android version |

## Privacy

The app collects sensitive data: age, gender, encounter times, and app usage. Obtain ethics approval and informed consent before using it, and restrict access with Firestore security rules.

## Citation

Please cite the paper if you use this code:

```bibtex
@inproceedings{meinhardt2027closeencounters,
  author    = {Meinhardt, Luca-Maxim and Dragic, Manuela and Lehle, Ronja and Ppali, Sophia and Rukzio, Enrico},
  title     = {Close Encounters: An Empirical Field-Study on Effects of Interventions Mitigating Phubbing Behavior},
  booktitle = {Proceedings of the 2027 CHI Conference on Human Factors in Computing Systems (CHI '27)},
  year      = {2027},
  location  = {Pittsburgh, PA, USA},
  publisher = {Association for Computing Machinery},
  address   = {New York, NY, USA},
  isbn      = {979-8-4007-3071-9},
  doi       = {10.1145/3856830.3875721}
}
```

## License

[MIT](LICENSE)
