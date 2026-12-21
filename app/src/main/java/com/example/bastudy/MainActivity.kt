package com.example.bastudy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ContentValues.TAG
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import com.google.firebase.firestore.FirebaseFirestore
import org.altbeacon.beacon.Beacon
import org.altbeacon.beacon.BeaconManager
import org.altbeacon.beacon.Identifier
import org.altbeacon.beacon.MonitorNotifier
import org.altbeacon.beacon.RangeNotifier
import org.altbeacon.beacon.Region
import org.altbeacon.beacon.service.RunningAverageRssiFilter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date


class MainActivity : AppCompatActivity() {

    // UI elements
    private lateinit var toolbar: Toolbar
    private lateinit var animationCircle_1: ImageView
    private lateinit var animationCircle_2: ImageView
    private lateinit var startStudy_button: Button

    // animation
    private var animationHandler: Handler = Handler()

    // altbeacon foreground service
    private lateinit var customUUID: String
    private lateinit var region: Region
    private lateinit var beaconManager: BeaconManager

    // for compensation of little bug in monitoring (takes the second "no beacons detected" for real)
    private var compensationHandler: Handler = Handler()

    private var compensationBool: Boolean = false

    private lateinit var entryDate: String
    private lateinit var exitDate: String

    private var entryTime: Long = 0
    private var exitTime: Long = 0

    // init firebase firestore for sending data to cloud
    private var db: FirebaseFirestore = FirebaseFirestore.getInstance()

    /**
     * TAGs for Logging
     * shortcuts for Logging:
     * * 00 error/fail/exit
     * * 01 success/entry
     * * 02 temp
     */
    private val TAG_MONITORING = "MainActivity_Monitoring"
    private val TAG_RANGING = "MainActivity_Ranging"
    private val TAG_FIREBASE_MAIN = "MainActivity_Firebase"
    private val TAG_BEACON_FOREGROUNGSERVICE = "MainActivity_BeaconForegroundService"


    /**
     * listeners are shared by all instances of MainActivity
     * * restarting the service reuses them, so nothing is logged twice
     * * running encounters and phone uses are kept
     */
    companion object{
        private val bluetoothReceiver = BluetoothReceiver()
        private var screenUnlockReceiver: BroadcastReceiver? = null
        private var receiverContext: Context? = null
        private var activeMonitoringObserver: Observer<Int>? = null
    }

    val filter = IntentFilter().apply {
        addAction(Intent.ACTION_USER_PRESENT)
        addAction(Intent.ACTION_SCREEN_OFF)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        /**
         * when first init
         * * starts StudyInformationActivity()
         *      * starts InitPermissionCheckActivity()
         *          * starts StudyRegistrationActivity()
         *
         * * marks app as opened if subject data saved in StudyRegistrationActivity()
         * * button to start study -> start ScanService and BeaconAdvertService
         * * marks study as started if Services started
         */
        if(!AppPreferences.openedBefore(this)){
            // never opened before
            val intent = Intent(this, InitActivity::class.java)
            startActivity(intent)
        }

        // start study
        if(!AppPreferences.startedStudy(this)){
            startStudy_button = findViewById(R.id.bt_startStudyMain)
            startStudy_button.visibility = View.VISIBLE
            startStudy_button.setOnClickListener {
                startWhenReady {
                    startBeaconScanService()
                    // set study duration (start date, switch mode date, end date)
                    setUpStudyStart()
                    startPulse(10_000)
                    AppPreferences.markStudyAsStarted(this)
                    startStudy_button.visibility = View.INVISIBLE
                }
            }
        }

        // init UI
        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)

        animationCircle_1 = findViewById(R.id.img_animationcircle_1)
        animationCircle_2 = findViewById(R.id.img_animationcircle_2)

        if(AppPreferences.openedBefore(this) && AppPreferences.startedStudy(this)){
            startPulse(3_000)
        }

    }


    /**
     * if study starts start animation for 10 seconds
     */
    private fun startPulse(delay: Long){
        runnable.run()
        animationHandler.postDelayed({
            stopPulse()
        }, delay)
    }

    private fun stopPulse(){
        animationHandler.removeCallbacks(runnable)
    }

    private var runnable = object : Runnable{
        override fun run() {
            animationCircle_1.animate().scaleX(4f).scaleY(4f).alpha(0f).setDuration(1200)
                .withEndAction{
                    animationCircle_1.scaleX = 1f
                    animationCircle_1.scaleY = 1f
                    animationCircle_1.alpha = 1f
                }
            animationCircle_2.animate().scaleX(4f).scaleY(4f).alpha(0f).setDuration(1000)
                .withEndAction{
                    animationCircle_2.scaleX = 1f
                    animationCircle_2.scaleY = 1f
                    animationCircle_2.alpha = 1f
                }
            animationHandler.postDelayed(this, 1500)
        }

    }

    /**
     * navigation bar
     * * restart scanservice
     * * study informations
     * * permissions to check
     * * about study participant
     * * questionaires
     */
    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_burger -> {
                showPopupMenu(findViewById(R.id.menu_burger))
                return true
            }
            else -> return super.onOptionsItemSelected(item)
        }
    }

    private fun showPopupMenu(view: View) {
        val popup = PopupMenu(ContextThemeWrapper(this, R.style.PopupMenuStyle), view)
        val inflater: MenuInflater = popup.menuInflater
        inflater.inflate(R.menu.burger_menu, popup.menu)

        popup.setOnMenuItemClickListener { menuItem ->
            if(menuItem.itemId == R.id.bt_about){
                finish()
                intent = Intent(this, AboutActivity::class.java)
                startActivity(intent)

            } else if(menuItem.itemId == R.id.bt_participant){
                finish()
                intent = Intent(this, AboutParticipantActivity::class.java)
                startActivity(intent)

            } else if(menuItem.itemId == R.id.bt_permissions){
                finish()
                if(Build.VERSION.SDK_INT < Build.VERSION_CODES.Q){
                    // 6+ (M)
                    intent = Intent(this, PermissionActivityM::class.java)
                } else if(Build.VERSION.SDK_INT < Build.VERSION_CODES.S){
                    // 10+ (Q)
                    intent = Intent(this, PermissionActivityQ::class.java)
                } else if(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU){
                    // 12 (S)
                    intent = Intent(this, PermissionActivityS::class.java)
                } else{
                    // 13+ (Tiramisu)
                    intent = Intent(this, PermissionActivityTiramisu::class.java)
                }
                startActivity(intent)

            } else if(menuItem.itemId == R.id.bt_restart){
                // accessibility service permission gets killed if app was killed
                if(ContextCompat.checkSelfPermission(this, android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE) != PackageManager.PERMISSION_GRANTED){
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    this.startActivity(intent) }
                startWhenReady {
                    startBeaconScanService()
                    startPulse(10_000)

                    val dialogBuilder = AlertDialog.Builder(this, R.style.CustomDialogStyle)
                    val dialogView = layoutInflater.inflate(R.layout.dialog_bluetooth, null)
                    dialogBuilder.setView(dialogView)
                    val alertDialog = dialogBuilder.create()
                    val buttonOK: Button = dialogView.findViewById(R.id.ok_button)
                    buttonOK.setOnClickListener { alertDialog.dismiss() }
                    alertDialog.show()
                }

            } else if(menuItem.itemId == R.id.bt_linkToQuestionaire){
                if(Date().after(AppPreferences.getEndDate(this))){
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("${InternAttributes().finalSurveylink}" + "&subjectID=${AppPreferences.getSubjectID(this)}"))
                    startActivity(intent)
                    finish()
                } else{
                    // chance to recall questionnaire
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("${InternAttributes().surveylink}" + "&subjectID=${AppPreferences.getSubjectID(this)}" + "&interactionID=${AppPreferences.getLastInteractionID(this)}"))
                    startActivity(intent)
                    finish()

                    // no chance to recall questionnaire
                    /*
                    val dialogBuilder = AlertDialog.Builder(this, R.style.CustomDialogStyle)
                    val dialogView = layoutInflater.inflate(R.layout.dialog_questionaire, null)
                    dialogBuilder.setView(dialogView)
                    val alertDialog = dialogBuilder.create()
                    val buttonOK: Button = dialogView.findViewById(R.id.ok_button)
                    buttonOK.setOnClickListener { alertDialog.dismiss() }
                    alertDialog.show()
                     */
                }
            }
            true
        }

        popup.show()
    }

    private fun startBeaconScanService(){

        customUUID = AppPreferences.getStudyUUID(this)
        region = Region("myBeaconRegion", Identifier.parse(customUUID), null, null)

        /**
         * registers receivers:
         * * screenUnlockReceiver -> inits interventions if lock/unlock phone while social interaction
         * * bluetoothReceiver -> starts altbeacon advertising if bluetooth enables
         */
        unregisterReceivers()
        val unlockReceiver = screenUnlockReceiver ?:
            if(AppPreferences.getStudyStartMode(this).equals("A")){
                // start study mode A
                ScreenUnlockReceiverStartModeA()
            } else{
                // start study mode B
                ScreenUnlockReceiverStartModeB()
            }
        screenUnlockReceiver = unlockReceiver
        registerReceiver(unlockReceiver, filter)
        registerReceiver(bluetoothReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        receiverContext = this

        beaconManager = BeaconManager.getInstanceForApplication(this)

        /**
         * beaconManager.setBackground... defines how scanning for altbeacon if services goes to background
         * e.g. doze-mode or locked screen
         * BackgroundScanPeriod := duration of scanperiod
         * BackgroundBetweenScanPeriod := duration between scanperiods
         *
         * same for beaconManager.setForeground...
         *
         * scans every 10 seconds for > 1 second for specific altbeacon
         */
        beaconManager.setBackgroundScanPeriod(1100)
        beaconManager.setBackgroundBetweenScanPeriod(10000)

        beaconManager.setForegroundScanPeriod(1100)
        beaconManager.setForegroundBetweenScanPeriod(10000)

        // TODO: check if works
        BeaconManager.setRssiFilterImplClass(RunningAverageRssiFilter::class.java)

        // library throws an exception if this is called while the scan service is already running
        if(!beaconManager.isAnyConsumerBound){
            setUpForegroundService()
        }

        beaconManager.startMonitoring(region)
        beaconManager.startRangingBeacons(region)

        val regionViewModel = beaconManager.getRegionViewModel(region)
        //regionViewModel.rangedBeacons.observeForever(rangingObserver)
        if(activeMonitoringObserver == null){
            regionViewModel.regionState.observeForever(monitoringObserver)
            activeMonitoringObserver = monitoringObserver
        }

        /**
         * accessibility service to check which app will be used while being social
         */
        val serviceIntent = Intent(this, MyAccessibilityService::class.java)
        this.startService(serviceIntent)

        bluetoothReceiver.startBeaconTransmission(this)

    }

    /**
     * removes receivers of a previous start, so they are never registered twice
     */
    private fun unregisterReceivers(){
        val context = receiverContext ?: return
        for(receiver in listOfNotNull(screenUnlockReceiver, bluetoothReceiver)){
            try {
                context.unregisterReceiver(receiver)
            } catch (e: IllegalArgumentException) {
                // already removed by the system
            }
        }
        receiverContext = null
    }

    /**
     * setup beaconscan-foregroundservice
     * https://altbeacon.github.io/android-beacon-library/foreground-service.html
     */
    private fun setUpForegroundService(){
        val builder = Notification.Builder(this, "MainActivity")
        builder.setSmallIcon(R.drawable.ic_main_reduced)
        //builder.setOngoing(true)
        //builder.setAutoCancel(false)
        builder.setContentTitle("Thank you for participating this study! :)")
        builder.setContentText("Please don't turn off Bluetooth, GPS, internet.")
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT + PendingIntent.FLAG_IMMUTABLE)
        builder.setContentIntent(pendingIntent);
        val channel =  NotificationChannel("beacon-ref-notification-id", "My Notification Name", NotificationManager.IMPORTANCE_DEFAULT)
        channel.setDescription("My Notification Channel Description")
        val notificationManager =  getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel);
        builder.setChannelId(channel.getId());
        Log.d(TAG_BEACON_FOREGROUNGSERVICE, "Calling enableForegroundServiceScanning")
        BeaconManager.getInstanceForApplication(this).enableForegroundServiceScanning(builder.build(), 456);
        Log.d(TAG_BEACON_FOREGROUNGSERVICE, "Back from  enableForegroundServiceScanning")
    }

    /**
     * beacons := all beacons in region (customUUID)
     * set up a Live Data observer so this Activity can get beacon data from the Application class
     * observer will be called each time a new list of beacons is ranged (typically ~1 second in the foreground)
     * handles with recognized beacons (customUUID from region)
     */
    private var isRangingStarted: Boolean = false
    private var startedSessionTimer: Boolean = false

    val circleBuffer: CircleBuffer = CircleBuffer(4)
    private fun startRanging() {
        if (!isRangingStarted) {
            Log.d(TAG_RANGING, "started ranging")
            beaconManager.addRangeNotifier(object : RangeNotifier{
                override fun didRangeBeaconsInRegion(beacons: MutableCollection<Beacon>?, region: Region?) {
                    if (beacons != null) {
                        for(beacon: Beacon in beacons){
                            Log.d(TAG_RANGING, "02 detect beacon ${beacon.distance} metres nearby")
                            circleBuffer.append(beacon.distance)
                            Log.d(TAG_RANGING, "average: ${circleBuffer.average()}")
                            //if(circleBuffer.average() < 3){
                            if(circleBuffer.average() < 4){
                                compensationBool = true
                                SocialContactManager.updateSocialInteractionStatus(true)
                                /**
                                 * only starting new social session timer once per session
                                 * * startedSessionTimer == FALSE --> register new session
                                 * * startedSessionTimer == TRUE --> session already registered --> no new session
                                 */
                                if(!startedSessionTimer){
                                    // start timer for social interaction's duration
                                    entryTime = System.currentTimeMillis()
                                    Log.d(TAG_RANGING, "01 started session timer at ${android.text.format.DateFormat.format("HH:mm:ss", (entryTime))}")
                                    entryDate = SimpleDateFormat("dd/MM/yyyy").format(Date()).toString()
                                    startedSessionTimer = true
                                }
                                // stop survey timer because detected beacon again
                                AppPreferences.setStopSurveyTimer(this@MainActivity, true)
                                // show survey because a social interaction was registered
                                //TODO: check AppPreferences.setShowSurvey(this@MainActivity, true)
                                Log.d(TAG_RANGING, "01 social interaction (distance < 3 metres)")
                            } else{
                                SocialContactManager.updateSocialInteractionStatus(false)
                                Log.d(TAG_RANGING, "00 no social interaction (distance > 3 metres)")
                                compensationBool = false
                            }
                        }
                    }
                }
            })
            isRangingStarted = true
        }
    }

    private fun stopRanging() {
        beaconManager.removeAllRangeNotifiers()
        Log.d(TAG_RANGING, "stopped ranging")
        isRangingStarted = false
    }

    /**
     * monitoring checks if device has entered or left the beacon region
     */
    val monitoringObserver = Observer<Int> { state ->
        if(Date().before(AppPreferences.getEndDate(this)) || Date().equals(AppPreferences.getEndDate(this))){
            if (state == MonitorNotifier.INSIDE) {
                Log.d(TAG_MONITORING, "01 inside")

                startRanging()

            }
            else if(state == MonitorNotifier.OUTSIDE){
                Log.d(TAG_MONITORING, "02 outside/still inside")
                compensationBool = false
                // waiting 30 seconds until really detecting out of beaconrange
                // because of compenstion from failures (jumps outside without being outside -> depends on device)
                compensateScanFails()
            }
        }
    }

    /**
     * compensateScanFails() checks if device is really out of beacon range
     * triggered in monitoringObserver if state == MonitorNotifier.OUTSIDE
     * compensation of wrong detected OUTSIDE-jumps
     * failure quantity depends on device-model and android version
     *
     * if really out of range, sending social-interaction log (duration, ID, day) to firestore
     * and calls calculateNextQuestionnaireTime() for potentially next questionnaire
     */
    private fun compensateScanFails(){
        compensationHandler.postDelayed(
            /**
             * only sending data and starting processes if
             * * compensationBool == FALSE --> there was no beacon detection (again) since the last 30 seconds
             * * startedSessionTimer == TRUE --> detected beacon via ranging (not only because of INSIDE)
             */
            { if(!compensationBool && startedSessionTimer){
                Log.d(TAG_MONITORING, "00 outside")
                stopRanging()
                SocialContactManager.updateSocialInteractionStatus(false)
                exitTime = System.currentTimeMillis()
                exitDate = SimpleDateFormat("dd/MM/yyyy").format(Date()).toString()
                Log.d(TAG_RANGING, "00 stopped session timer at ${android.text.format.DateFormat.format("HH:mm:ss", (exitTime))}")

                var socialInteraction = hashMapOf<String, String>()
                socialInteraction.put("subjectID", AppPreferences.getSubjectID(this))
                socialInteraction.put("dateStartOfInteraction", entryDate)
                socialInteraction.put("startOfInteraction", android.text.format.DateFormat.format("HH:mm:ss", entryTime).toString())
                socialInteraction.put("dateEndOfInteraction", exitDate)
                socialInteraction.put("endOfInteraction", android.text.format.DateFormat.format("HH:mm:ss", exitTime).toString())
                AppPreferences.setLastInteractionID(this, "${AppPreferences.getSubjectID(this)} ${System.currentTimeMillis()}")
                db
                    .collection("socialInteraction")
                    .document(AppPreferences.getLastInteractionID(this).toString()).set(socialInteraction)
                    .addOnSuccessListener { documentReference -> Log.d(TAG_FIREBASE_MAIN, "01 success on sending socialInteraction to firebase") }
                    .addOnFailureListener { e -> Log.w(TAG_FIREBASE_MAIN, "00 error on sending socialInteraction to firebase", e) }

                //set countertime for questionnaire -> shows questionnaire in 10 minutes if there is no further interaction
                AppPreferences.setStopSurveyTimer(this, false)

                if(AppPreferences.getUsedPhone(this)){
                    AppPreferences.setShowSurvey(this, true)
                }
                calculateNextQuestionnaireTime(Date())

                startedSessionTimer = false
                circleBuffer.clearBuffer()

            } },
            30000)
    }

    private fun calculateNextQuestionnaireTime(currentTime: Date){
        val d: Calendar = Calendar.getInstance()
        d.setTime(currentTime)
        d.add(Calendar.MINUTE, 5)
        val timeForNextQuestionnaire: Date = d.time
        AppPreferences.setNextQuestionnaireTime(this, timeForNextQuestionnaire)
        Log.d(TAG, "Next questionnaire at ${timeForNextQuestionnaire.toString()}")
    }

    /**
     * runs start() as soon as bluetooth and location are enabled (both required for BLE-Scan)
     * if one is disabled, asks user to enable it and continues when the user returns
     * if user does not enable it, nothing is started and the user has to tap again
     */
    private fun startWhenReady(start: () -> Unit){
        pendingStart = start
        if(!isBluetoothEnabled()){
            isRequestedSettingEnabled = ::isBluetoothEnabled
            settingsRequest.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else if(!isGPSEnabled()){
            isRequestedSettingEnabled = ::isGPSEnabled
            settingsRequest.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        } else{
            pendingStart = null
            start()
        }
    }

    private var pendingStart: (() -> Unit)? = null
    private var isRequestedSettingEnabled: () -> Boolean = { false }
    private val settingsRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val start = pendingStart
        pendingStart = null
        if(start != null && isRequestedSettingEnabled()){
            startWhenReady(start)
        }
    }

    private fun isBluetoothEnabled(): Boolean{
        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        return bluetoothManager.adapter.isEnabled
    }

    private fun isGPSEnabled(): Boolean{
        val locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
    }

    /**
     * setting studystarttime in sharedPreferences
     * switching study-mode will base on this
     */
    private fun setUpStudyStart(){
        val dateFormat = SimpleDateFormat("dd/MM/yyyy")

        // start date of study
        val startDate = Date()
        val formattedDate = dateFormat.format(startDate)
        AppPreferences.setStartTimeOfStudy(this, formattedDate.toString())


        // end date of study
        val c: Calendar = Calendar.getInstance()
        c.setTime(startDate)
        c.add(Calendar.DATE, AppPreferences.getStudyDuration(this))
        val endDate: Date = c.time
        val formattedEndDate = dateFormat.format(endDate)
        AppPreferences.setEndDate(this, formattedEndDate)

        // date when switch to study mode B
        val d: Calendar = Calendar.getInstance()
        d.setTime(startDate)
        d.add(Calendar.DATE, AppPreferences.getDaysTillStudyModeSwitch(this))
        val switchDate: Date = d.time
        val formattedSwitchDate = dateFormat.format(switchDate)
        AppPreferences.setSwitchDate(this, formattedSwitchDate)

        var studyStart = hashMapOf<String, String>()
        studyStart.put("subjectID", AppPreferences.getSubjectID(this))
        studyStart.put("studyStart", formattedDate)
        studyStart.put("studyEnd", formattedEndDate)
        studyStart.put("switchedStudyMode", formattedSwitchDate)
        db
            .collection("studyDurations")
            .document("${AppPreferences.getSubjectID(this)} ${System.currentTimeMillis()}").set(studyStart)
            .addOnSuccessListener { documentReference -> Log.d(TAG_FIREBASE_MAIN, "01 success on sending studyDuration to firebase") }
            .addOnFailureListener { e -> Log.w(TAG_FIREBASE_MAIN, "00 error on sending studyDuration to firebase", e) }

    }

}