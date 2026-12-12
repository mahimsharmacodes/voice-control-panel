package app.voicepanel.features.phonecontrol

import android.app.Activity
import android.content.Intent
import android.provider.MediaStore
import app.voicepanel.accessibility.Selector
import app.voicepanel.core.Command
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import kotlinx.coroutines.delay

/** "open camera", "take a photo", "take a selfie", "record a video". */
object CameraHandler : TemplateHandler(
    "(open|launch|start) [the] camera [app]",
    "camera",
    "camera (kholo|khol do|open karo|chalao)",
    "(take|click|capture|shoot) [(a|the)] (photo|picture|pic|snap|selfie|video)",
    "(record|shoot|start recording) [a] video",
    "(photo|selfie|video) (lo|le lo|kheencho|khicho|banao)",
) {
    override val id = "phonecontrol.camera"
    override val examples = listOf("take a photo", "take a selfie", "open camera")

    private val SHUTTER = listOf(
        "Shutter", "Take photo", "Take picture", "Capture", "Take a photo", "Photo shutter",
        "Start recording", "Record video", "Record",
    )

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val t = command.text
        val video = Regex("\\b(video|record|recording)\\b").containsMatchIn(t)
        val selfie = Regex("\\b(selfie|front)\\b").containsMatchIn(t)
        val capture = Regex("\\b(take|click|capture|shoot|record|lo|le|kheencho|khicho|banao)\\b").containsMatchIn(t)

        val intent = Intent(
            if (video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        )
        if (selfie) {
            // Not an official extra, but honoured by many camera apps.
            intent.putExtra("android.intent.extras.CAMERA_FACING", 1)
            intent.putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
            intent.putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
        }
        if (!ctx.launch(intent)) return CommandResult.Failure("I couldn't open the camera.")
        if (!capture) return CommandResult.Success("Opening the camera.")

        // Press the shutter if screen control is on: by label/description only.
        val automator = ctx.automator
            ?: return CommandResult.Success("Camera is open. Tap the shutter to take it.")
        val ownPkg = ctx.appContext.packageName
        val end = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < end && automator.currentPackage() == ownPkg) delay(150)
        delay(1200) // let the viewfinder settle; we still find the button by label below
        val clicked = automator.click(Selector(anyText = SHUTTER), timeoutMs = 3000, useOcr = false)
        return if (clicked) CommandResult.Success(if (video) "Recording started." else "Done, photo taken.")
        else CommandResult.Success("Camera is open. Tap the shutter to take it.")
    }
}

/** "take a screenshot". Uses the accessibility global action, after hiding Voice Panel. */
object ScreenshotHandler : TemplateHandler(
    "(take|capture|grab) [a] (screenshot|screen shot|screen capture)",
    "screenshot",
    "screen shot",
    "screenshot (lo|le lo|le do)",
) {
    override val id = "phonecontrol.screenshot"
    override val examples = listOf("take a screenshot")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val automator = ctx.requireAutomator()
        // Capture the app underneath, not Voice Panel itself.
        val ownPkg = ctx.appContext.packageName
        (ctx.activityContext as? Activity)?.moveTaskToBack(true)
        val end = System.currentTimeMillis() + 2000
        while (System.currentTimeMillis() < end && automator.currentPackage() == ownPkg) delay(100)
        delay(400) // window close animation
        return if (automator.screenshot()) CommandResult.Success("Screenshot taken.")
        else CommandResult.Failure("I couldn't take a screenshot.")
    }
}
