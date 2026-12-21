# Close Encounters: Android App

Source code of the Android study app used in:

> **Close Encounters: An Empirical Field-Study on Effects of Interventions Mitigating Phubbing Behavior**
> Luca-Maxim Meinhardt, Manuela Dragic, Ronja Lehle, Sophia Ppali, and Enrico Rukzio.
> CHI '27, May 10–14, 2027, Pittsburgh, PA, USA. https://doi.org/10.1145/3856830.3875721

The app detects when two study partners engage in a social encounter, logs their phone use during that time, and can show an overlay that makes them aware of it. 

## How it works

1. **Detect encounters:** Both phones of a dyad broadcast and scan for a shared Bluetooth beacon ID. An encounter starts when the average estimated distance drops below 3.6 m.
2. **Log phone use:** During an encounter, the app records when the phone is unlocked and locked, and which apps are opened.
3. **Intervene:** In condition B, unlocking the phone during an encounter shows an awareness overlay. Condition A only logs.
4. **Survey:** After an encounter with phone use, a notification links to an online questionnaire.

Each phone starts in condition A or B and switches after a set number of days. Data is stored in Firebase Firestore.

## Setup

Requires Android Studio Giraffe (2022.3.1) or later, JDK 17, and two phones with Android 9 (API 28) or later.

1. Create a Firebase project with Firestore and register an Android app with the package name `com.example.bastudy`.
2. Download its `google-services.json` into `app/`. The build fails without this file.
3. Set the Firestore rules. The app doesn't sign users in, so it needs permission to write, but nobody should be able to read:

   ```
   rules_version = '2';
   service cloud.firestore {
     match /databases/{database}/documents {
       match /{collection}/{id} {
         allow create: if collection in
           ['subjectAttributes', 'studyDurations', 'socialInteraction', 'phoneUse'];
       }
     }
   }
   ```

4. Replace the survey links in `InternAttributes.kt` with your own. The app appends `&subjectID=…`, `&condition=…`, and `&interactionID=…`, so your links must already contain a `?`.
5. Open the repository in Android Studio and set the Gradle JDK to 17 (Settings → Build, Execution, Deployment → Build Tools → Gradle). The Java version bundled with recent Android Studio releases is too new for this project.
6. Sync Gradle and run the app on both phones.

## Running a study

1. On first launch, enter a four-digit group ID (the same on both phones of a dyad), the study duration, the day of the condition switch, and the starting condition.
2. Grant all permissions. Turn on the accessibility service too: the app doesn't check it, but no app usage is logged without it.
3. Register the participant and tap **start study**.
4. Turn Bluetooth off and on once, because broadcasting only starts when Bluetooth is switched on.

After a phone restart, open the app, choose **restart** in the menu, and turn Bluetooth off and on again.

**Android 12 (API 31):** the setup doesn't ask for the Bluetooth permission ("Nearby devices"). Grant it in the system settings before starting the study.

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
