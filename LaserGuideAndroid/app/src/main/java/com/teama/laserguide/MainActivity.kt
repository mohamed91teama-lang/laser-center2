package com.teama.laserguide

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.usb.UsbDevice
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.jiangdg.ausbc.MultiCameraClient
import com.jiangdg.ausbc.callback.ICameraStateCallBack
import com.jiangdg.ausbc.callback.IPreviewDataCallBack
import com.jiangdg.ausbc.camera.bean.CameraRequest
import com.jiangdg.ausbc.render.env.RotateType
import com.teama.laserguide.databinding.ActivityMainBinding
import org.opencv.android.OpenCVLoader
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val processor = LaserProcessor()
    private val isProcessing = AtomicBoolean(false)

    private var cameraClient: MultiCameraClient? = null
    private val usbDevices = mutableListOf<UsbDevice>()
    private var currentCamera: MultiCameraClient.ICamera? = null

    // Default language: English ("en")
    private var lang = "en"
    private var settingsVisible = false

    private var sMin = 170
    private var minArea = 20
    private var aspectMin = 0.45
    private var filterShape = true
    private var roiRadius = 330
    private var centerTol = 5

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (!OpenCVLoader.initLocal()) {
            Toast.makeText(this, "OpenCV initialization failed", Toast.LENGTH_LONG).show()
        }

        setupUi()
        retranslate()
        drawNoCamera("no_cam")

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 100)
        } else {
            initUsbCamera()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) {
            initUsbCamera()
        }
    }

    private fun setupUi() {
        binding.btnSettings.setOnClickListener {
            settingsVisible = !settingsVisible
            binding.settingsScroll.visibility = if (settingsVisible) View.VISIBLE else View.GONE
            retranslate()
        }

        // Language radio buttons (English default)
        binding.rbEn.isChecked = true
        binding.rgLang.setOnCheckedChangeListener { _, checkedId ->
            lang = if (checkedId == R.id.rbAr) "ar" else "en"
            retranslate()
        }

        // Sliders
        binding.sbSaturation.progress = sMin
        binding.sbSaturation.setOnSeekBarChangeListener(simpleSeek { p -> sMin = p })

        binding.sbMinArea.progress = minArea
        binding.sbMinArea.setOnSeekBarChangeListener(simpleSeek { p -> minArea = maxOf(1, p) })

        binding.sbRoundness.progress = (aspectMin * 20).toInt()
        binding.sbRoundness.setOnSeekBarChangeListener(simpleSeek { p -> aspectMin = p / 20.0 })

        binding.cbFilterShape.isChecked = filterShape
        binding.cbFilterShape.setOnCheckedChangeListener { _, isChecked -> filterShape = isChecked }

        binding.sbRoiRadius.progress = roiRadius - 30
        binding.sbRoiRadius.setOnSeekBarChangeListener(simpleSeek { p -> roiRadius = p + 30 })

        binding.sbDeadband.progress = centerTol
        binding.sbDeadband.setOnSeekBarChangeListener(simpleSeek { p -> centerTol = p })
    }

    private fun simpleSeek(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            onChange(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }

    private fun retranslate() {
        binding.tvHeader.text = Texts.get(lang, "header")
        binding.btnSettings.text = Texts.get(lang, if (settingsVisible) "settings_close" else "settings_btn")
        binding.btnSettings.setTextColor(Color.parseColor(if (settingsVisible) "#00D9FF" else "#8A8A8A"))

        binding.lblLang.text = Texts.get(lang, "language")
        binding.lblCamera.text = Texts.get(lang, "camera")
        binding.lblMaskPreview.text = Texts.get(lang, "mask_preview")
        binding.lblLaserPower.text = Texts.get(lang, "laser_power")
        binding.lblSaturation.text = Texts.get(lang, "saturation")
        binding.lblFilterSection.text = Texts.get(lang, "filter_section")
        binding.lblMinArea.text = Texts.get(lang, "min_area")
        binding.lblRoundness.text = Texts.get(lang, "roundness")
        binding.cbFilterShape.text = Texts.get(lang, "filter_check")
        binding.lblCentering.text = Texts.get(lang, "centering")
        binding.lblRoiRadius.text = Texts.get(lang, "roi_radius")
        binding.lblDeadband.text = Texts.get(lang, "deadband")
        binding.lblLiveData.text = Texts.get(lang, "live_data")
        binding.tvCredit.text = Texts.get(lang, "credit")
        binding.tvPhone.text = Texts.get(lang, "phone")
    }

    // ==================== USB OTG CAMERA ====================
    private fun initUsbCamera() {
        cameraClient = MultiCameraClient(this, object : MultiCameraClient.IDeviceConnectCallBack {
            override fun onAttachDev(device: UsbDevice?) {
                device ?: return
                if (!usbDevices.any { it.deviceId == device.deviceId }) {
                    usbDevices.add(device)
                    updateCameraSpinner()
                }
                if (currentCamera == null) {
                    cameraClient?.requestPermission(device)
                }
            }

            override fun onDetachDec(device: UsbDevice?) {
                device ?: return
                usbDevices.removeAll { it.deviceId == device.deviceId }
                updateCameraSpinner()
                if (usbDevices.isEmpty()) {
                    currentCamera = null
                    runOnUiThread { drawNoCamera("cam_disconnected") }
                }
            }

            override fun onConnectDev(device: UsbDevice?, ctrlBlock: com.jiangdg.usb.USBMonitor.UsbControlBlock?) {
                device ?: return
                ctrlBlock ?: return
                val cam = cameraClient?.generateCamera(this@MainActivity, device) ?: return
                currentCamera = cam
                val req = CameraRequest.Builder()
                    .setPreviewWidth(LaserProcessor.W)
                    .setPreviewHeight(LaserProcessor.H)
                    .setRenderMode(CameraRequest.RenderMode.NORMAL)
                    .setDefaultRotateType(RotateType.ANGLE_0)
                    .setAudioSource(CameraRequest.AudioSource.NONE)
                    .create()

                cam.setCameraStateCallBack(object : ICameraStateCallBack {
                    override fun onCameraState(
                        self: MultiCameraClient.ICamera,
                        code: ICameraStateCallBack.State,
                        msg: String?
                    ) {
                        if (code == ICameraStateCallBack.State.CLOSED ||
                            code == ICameraStateCallBack.State.ERROR
                        ) {
                            runOnUiThread { drawNoCamera("cam_disconnected") }
                        }
                    }
                })

                cam.addPreviewDataCallBack(object : IPreviewDataCallBack {
                    override fun onPreviewData(
                        data: ByteArray?,
                        width: Int,
                        height: Int,
                        format: IPreviewDataCallBack.DataFormat
                    ) {
                        if (data == null || !isProcessing.compareAndSet(false, true)) return
                        try {
                            val rgba = nv21ToRgba(data, width, height)
                            val cfg = ProcessConfig(
                                sMin = sMin,
                                minArea = minArea,
                                aspectMin = aspectMin,
                                filterShape = filterShape,
                                roiRadius = roiRadius,
                                centerTol = centerTol,
                                lang = lang
                            )
                            val res = processor.process(rgba, cfg)
                            rgba.release()

                            runOnUiThread {
                                binding.ivPreview.setImageBitmap(res.frameBitmap)
                                binding.ivMask.setImageBitmap(res.maskBitmap)
                                binding.tvInfo.text = res.infoText
                            }
                        } catch (_: Exception) {
                        } finally {
                            isProcessing.set(false)
                        }
                    }
                })

                cam.openCamera(null, req)
            }

            override fun onDisConnectDec(device: UsbDevice?, ctrlBlock: com.jiangdg.usb.USBMonitor.UsbControlBlock?) {
                currentCamera?.closeCamera()
                currentCamera = null
                runOnUiThread { drawNoCamera("cam_disconnected") }
            }

            override fun onCancelDev(device: UsbDevice?) {
                runOnUiThread { drawNoCamera("no_cam") }
            }
        })
        cameraClient?.register()
    }

    private fun nv21ToRgba(nv21: ByteArray, width: Int, height: Int): Mat {
        val yuv = Mat(height + height / 2, width, CvType.CV_8UC1)
        yuv.put(0, 0, nv21)
        val rgba = Mat()
        Imgproc.cvtColor(yuv, rgba, Imgproc.COLOR_YUV2RGBA_NV21)
        yuv.release()
        return rgba
    }

    private fun updateCameraSpinner() {
        runOnUiThread {
            val names = if (usbDevices.isEmpty()) {
                listOf("No OTG Camera")
            } else {
                usbDevices.mapIndexed { idx, d -> "OTG Cam $idx (${d.productName ?: d.deviceName})" }
            }
            val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, names)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            binding.spCamera.adapter = adapter
            binding.spCamera.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                    if (pos in usbDevices.indices) {
                        val dev = usbDevices[pos]
                        currentCamera?.closeCamera()
                        cameraClient?.requestPermission(dev)
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
    }

    private fun drawNoCamera(key: String) {
        val bmp = Bitmap.createBitmap(LaserProcessor.W, LaserProcessor.H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)

        val paintMain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 60, 60)
            textSize = 42f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        val paintHint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(160, 160, 160)
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }

        canvas.drawText(Texts.get("en", key), LaserProcessor.W / 2f, LaserProcessor.H / 2f, paintMain)
        canvas.drawText("Connect USB OTG Camera", LaserProcessor.W / 2f, LaserProcessor.H / 2f + 48f, paintHint)

        binding.ivPreview.setImageBitmap(bmp)
        binding.tvInfo.text = Texts.get(lang, "waiting_cam")
    }

    override fun onDestroy() {
        super.onDestroy()
        currentCamera?.closeCamera()
        cameraClient?.unRegister()
        cameraClient?.destroy()
    }
}
