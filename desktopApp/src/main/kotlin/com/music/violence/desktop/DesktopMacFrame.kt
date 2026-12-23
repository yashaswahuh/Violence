package com.music.violence.desktop

import com.sun.jna.Callback
import com.sun.jna.FunctionMapper
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Color
import java.awt.Toolkit
import java.awt.Window
import java.util.concurrent.atomic.AtomicBoolean

/**
 * macOS native window frame and vibrancy bridge via AppKit and Objective-C runtime (JNA).
 * Attaches an NSVisualEffectView to provide authentic macOS frosted glass materials
 * behind the window chrome.
 */
internal object DesktopMacFrame {

    private val installed = AtomicBoolean(false)
    @Volatile
    private var windowPtr: Pointer? = null
    @Volatile
    private var effectViewPtr: Pointer? = null
    @Volatile
    private var currentBackdropKind: Int = 0
    @Volatile
    private var currentMaximized: Boolean = false
    private val dragStartedResult = AtomicBoolean(false)

    private interface LibObjC : Library {
        fun objc_getClass(name: String): Pointer?
        fun sel_registerName(name: String): Pointer
        fun objc_allocateClassPair(superclass: Pointer, name: String, extraBytes: Long): Pointer?
        fun objc_registerClassPair(cls: Pointer)
        fun class_addMethod(cls: Pointer, name: Pointer, imp: Callback, types: String): Boolean
    }

    /**
     * Non-variadic JNA bindings for `objc_msgSend` so Apple Silicon ARM64 passes Double/Boolean/Long
     * in the proper registers rather than variadic stack slots.
     */
    private interface ObjCMsgSend : Library {
        fun msgSendPtr(self: Pointer, sel: Pointer): Pointer?
        fun msgSendPtrPtr(self: Pointer, sel: Pointer, arg1: Pointer?): Pointer?
        fun msgSendPtrLong(self: Pointer, sel: Pointer, arg1: Long): Pointer?
        fun msgSendPtrStr(self: Pointer, sel: Pointer, arg1: String): Pointer?
        fun msgSendBool(self: Pointer, sel: Pointer): Byte
        fun msgSendBoolPtr(self: Pointer, sel: Pointer, arg1: Pointer): Byte
        fun msgSendLong(self: Pointer, sel: Pointer): Long
        fun msgSendVoid(self: Pointer, sel: Pointer)
        fun msgSendVoidPtr(self: Pointer, sel: Pointer, arg1: Pointer?)
        fun msgSendVoidBool(self: Pointer, sel: Pointer, arg1: Boolean)
        fun msgSendVoidLong(self: Pointer, sel: Pointer, arg1: Long)
        fun msgSendVoidDouble(self: Pointer, sel: Pointer, arg1: Double)
        fun msgSendVoidPtrLongPtr(self: Pointer, sel: Pointer, arg1: Pointer, arg2: Long, arg3: Pointer?)
        fun msgSendPerformOnMain(
            self: Pointer,
            sel: Pointer,
            actionSel: Pointer,
            target: Pointer,
            arg: Pointer?,
            waitUntilDone: Boolean,
        )
        fun msgSendPerformSelectorOnMain(
            self: Pointer,
            sel: Pointer,
            actionSel: Pointer,
            arg: Pointer?,
            waitUntilDone: Boolean,
        )
    }

    private interface ActionCallback : Callback {
        fun invoke(self: Pointer, _cmd: Pointer, arg: Pointer?)
    }

    private val objc: LibObjC? by lazy {
        if (!DesktopPlatform.isMac) null
        else runCatching { Native.load("objc", LibObjC::class.java) }.getOrNull()
    }

    private val msgSend: ObjCMsgSend? by lazy {
        if (!DesktopPlatform.isMac) null
        else runCatching {
            Native.load(
                "objc",
                ObjCMsgSend::class.java,
                mapOf(Library.OPTION_FUNCTION_MAPPER to FunctionMapper { _, _ -> "objc_msgSend" }),
            )
        }.getOrNull()
    }

    // Keep strong references to callbacks so they are not garbage collected by JNA
    private val callbackRef = object : ActionCallback {
        override fun invoke(self: Pointer, _cmd: Pointer, arg: Pointer?) {
            runCatching {
                applyNativeBackdropOnMainThread(currentBackdropKind)
            }.onFailure {
                DesktopTrackLog.log("DesktopMacFrame main thread error: ${it.message}")
            }
        }
    }

    private val activateCallbackRef = object : ActionCallback {
        override fun invoke(self: Pointer, _cmd: Pointer, arg: Pointer?) {
            runCatching {
                activateAppOnMainThread()
            }.onFailure {
                DesktopTrackLog.log("DesktopMacFrame activate main thread error: ${it.message}")
            }
        }
    }

    private val cornerRadiusCallbackRef = object : ActionCallback {
        override fun invoke(self: Pointer, _cmd: Pointer, arg: Pointer?) {
            runCatching {
                applyCornerRadiusOnMainThread(currentMaximized)
            }.onFailure {
                DesktopTrackLog.log("DesktopMacFrame corner radius main thread error: ${it.message}")
            }
        }
    }

    private val startDragCallbackRef = object : ActionCallback {
        override fun invoke(self: Pointer, _cmd: Pointer, arg: Pointer?) {
            val started = runCatching { startDragOnMainThread() }.getOrElse {
                DesktopTrackLog.log("DesktopMacFrame drag main thread error: ${it.message}")
                false
            }
            dragStartedResult.set(started)
        }
    }

    private val helperInstance: Pointer? by lazy {
        initHelper()
    }

    private val selPerformOnMain: Pointer? by lazy {
        objc?.sel_registerName("performOnMainThread:on:withObject:waitUntilDone:")
    }

    private val selPerformSelectorOnMain: Pointer? by lazy {
        objc?.sel_registerName("performSelectorOnMainThread:withObject:waitUntilDone:")
    }

    private val selApplyBackdrop: Pointer? by lazy {
        objc?.sel_registerName("applyBackdrop:")
    }

    private val selActivateApp: Pointer? by lazy {
        objc?.sel_registerName("activateApp:")
    }

    private val selUpdateCornerRadius: Pointer? by lazy {
        objc?.sel_registerName("updateCornerRadius:")
    }

    private val selStartDrag: Pointer? by lazy {
        objc?.sel_registerName("startDrag:")
    }

    private val threadUtilities: Pointer? by lazy {
        Toolkit.getDefaultToolkit() // Ensure AWT native libs are loaded
        objc?.objc_getClass("ThreadUtilities")
    }

    private fun initHelper(): Pointer? {
        val o = objc ?: return null
        val send = msgSend ?: return null
        val nsObjectClass = o.objc_getClass("NSObject") ?: return null
        val clsName = "ViolenceMacFrameHelper"
        var cls = o.objc_getClass(clsName)
        if (cls == null) {
            cls = o.objc_allocateClassPair(nsObjectClass, clsName, 0L) ?: return null
            o.class_addMethod(cls, o.sel_registerName("applyBackdrop:"), callbackRef, "v@:@")
            o.class_addMethod(cls, o.sel_registerName("activateApp:"), activateCallbackRef, "v@:@")
            o.class_addMethod(cls, o.sel_registerName("updateCornerRadius:"), cornerRadiusCallbackRef, "v@:@")
            o.class_addMethod(cls, o.sel_registerName("startDrag:"), startDragCallbackRef, "v@:@")
            o.objc_registerClassPair(cls)
        }
        val selAlloc = o.sel_registerName("alloc")
        val selInit = o.sel_registerName("init")
        val alloc = send.msgSendPtr(cls, selAlloc) ?: return null
        return send.msgSendPtr(alloc, selInit)
    }

    private fun isMainThread(): Boolean {
        val o = objc ?: return false
        val send = msgSend ?: return false
        val nsThreadClass = o.objc_getClass("NSThread") ?: return false
        val selIsMainThread = o.sel_registerName("isMainThread")
        return runCatching {
            send.msgSendBool(nsThreadClass, selIsMainThread) != 0.toByte()
        }.getOrDefault(false)
    }

    private fun runOnMainThread(selector: Pointer?, waitUntilDone: Boolean = false): Boolean {
        val send = msgSend ?: return false
        val helper = helperInstance ?: return false
        val selAction = selector ?: return false
        val tu = threadUtilities
        val selPerform = selPerformOnMain
        if (tu != null && selPerform != null) {
            send.msgSendPerformOnMain(tu, selPerform, selAction, helper, helper, waitUntilDone)
            return true
        }
        val selNsPerform = selPerformSelectorOnMain ?: return false
        send.msgSendPerformSelectorOnMain(helper, selNsPerform, selAction, helper, waitUntilDone)
        return true
    }

    internal fun isObjcAvailable(): Boolean {
        val o = objc ?: return false
        val nsWindowClass = o.objc_getClass("NSWindow")
        val nsEffectClass = o.objc_getClass("NSVisualEffectView")
        return nsWindowClass != null && nsEffectClass != null
    }

    private fun isNSWindow(ptr: Pointer?): Boolean {
        if (ptr == null || ptr == Pointer.NULL) return false
        val o = objc ?: return false
        val send = msgSend ?: return false
        val nsWindowClass = o.objc_getClass("NSWindow") ?: return false
        val selIsKindOfClass = o.sel_registerName("isKindOfClass:")
        return runCatching {
            send.msgSendBoolPtr(ptr, selIsKindOfClass, nsWindowClass) != 0.toByte()
        }.getOrDefault(false)
    }

    private fun toNSWindow(handle: Pointer): Pointer {
        if (isNSWindow(handle)) return handle
        val o = objc ?: return handle
        val send = msgSend ?: return handle

        val selNsWindow = o.sel_registerName("nsWindow")
        val winFromNsWindow = runCatching {
            send.msgSendPtr(handle, selNsWindow)
        }.getOrNull()
        if (winFromNsWindow != null && isNSWindow(winFromNsWindow)) return winFromNsWindow

        val selWindow = o.sel_registerName("window")
        val winFromWindow = runCatching {
            send.msgSendPtr(handle, selWindow)
        }.getOrNull()
        if (winFromWindow != null && isNSWindow(winFromWindow)) return winFromWindow

        return handle
    }

    private fun findAppKitWindow(): Pointer? {
        val o = objc ?: return null
        val send = msgSend ?: return null
        val nsAppClass = o.objc_getClass("NSApplication") ?: return null
        val selSharedApp = o.sel_registerName("sharedApplication")
        val app = send.msgSendPtr(nsAppClass, selSharedApp) ?: return null

        val selKeyWindow = o.sel_registerName("keyWindow")
        val keyWin = send.msgSendPtr(app, selKeyWindow)
        if (keyWin != null && isNSWindow(keyWin)) return keyWin

        val selMainWindow = o.sel_registerName("mainWindow")
        val mainWin = send.msgSendPtr(app, selMainWindow)
        if (mainWin != null && isNSWindow(mainWin)) return mainWin

        val selWindows = o.sel_registerName("windows")
        val windows = send.msgSendPtr(app, selWindows) ?: return null
        val selCount = o.sel_registerName("count")
        val count = send.msgSendLong(windows, selCount)
        val selObjAtIndex = o.sel_registerName("objectAtIndex:")
        for (i in 0 until count) {
            val win = send.msgSendPtrLong(windows, selObjAtIndex, i) ?: continue
            if (isNSWindow(win)) return win
        }
        return null
    }

    private fun getWindowPointer(window: Window): Pointer? {
        try {
            val method = window.javaClass.getMethod("getWindowHandle")
            val handle = method.invoke(window) as? Long
            if (handle != null && handle != 0L) {
                return Pointer.createConstant(handle)
            }
        } catch (_: Throwable) {}

        // Fallback: search AppKit NSApplication windows
        findAppKitWindow()?.let { return it }

        // Fallback: AWT peer reflection
        return try {
            val peer = window.javaClass.getMethod("getPeer").invoke(window)
            val platformWindow = peer.javaClass.getMethod("getPlatformWindow").invoke(peer)
            var targetClass: Class<*>? = platformWindow.javaClass
            var field: java.lang.reflect.Field? = null
            while (targetClass != null && field == null) {
                field = runCatching { targetClass.getDeclaredField("ptr") }.getOrNull()
                targetClass = targetClass.superclass
            }
            if (field != null) {
                field.isAccessible = true
                val ptr = field.getLong(platformWindow)
                if (ptr != 0L) Pointer.createConstant(ptr) else null
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    /** Prepares the window for macOS transparency and vibrancy. */
    fun install(window: Window): Boolean {
        if (!DesktopPlatform.isMac) return false

        // Clear AWT background layers immediately on the caller thread
        window.background = Color(0, 0, 0, 0)
        (window as? javax.swing.RootPaneContainer)?.let { rpc ->
            rpc.contentPane?.background = Color(0, 0, 0, 0)
            (rpc.contentPane as? javax.swing.JComponent)?.isOpaque = false
            rpc.rootPane?.isOpaque = false
            rpc.rootPane?.background = Color(0, 0, 0, 0)
            rpc.rootPane?.putClientProperty("apple.awt.transparentTitleBar", true)
            rpc.rootPane?.putClientProperty("apple.awt.fullWindowContent", true)
        }

        val handle = getWindowPointer(window) ?: run {
            DesktopTrackLog.log("DesktopMacFrame: failed to obtain window pointer")
            return false
        }
        val nsWindow = toNSWindow(handle)
        if (!isNSWindow(nsWindow)) {
            DesktopTrackLog.log("DesktopMacFrame: pointer is not an NSWindow: $nsWindow")
            return false
        }
        windowPtr = nsWindow
        installed.set(true)

        if (isMainThread()) {
            runCatching { applyNativeBackdropOnMainThread(currentBackdropKind) }
        } else {
            runOnMainThread(selApplyBackdrop)
        }
        DesktopTrackLog.log("DesktopMacFrame: installed successfully on NSWindow $nsWindow")
        return true
    }

    /** Applies or removes the NSVisualEffectView native backdrop blur. */
    fun setBackdrop(nativeKind: Int): Boolean {
        if (!DesktopPlatform.isMac) return false
        if (!installed.get() || windowPtr == null) return false
        currentBackdropKind = nativeKind
        return if (isMainThread()) {
            runCatching {
                applyNativeBackdropOnMainThread(nativeKind)
            }.onFailure {
                DesktopTrackLog.log("DesktopMacFrame error: ${it.message}")
            }.getOrDefault(false)
        } else {
            runOnMainThread(selApplyBackdrop)
        }
    }

    /** Adjusts the vibrancy view corner radius to match the Compose window placement. */
    fun updateCornerRadius(maximized: Boolean) {
        if (!DesktopPlatform.isMac) return
        currentMaximized = maximized
        if (effectViewPtr == null) return
        if (isMainThread()) {
            runCatching { applyCornerRadiusOnMainThread(maximized) }
        } else {
            runOnMainThread(selUpdateCornerRadius)
        }
    }

    private fun applyCornerRadiusOnMainThread(maximized: Boolean) {
        val o = objc ?: return
        val send = msgSend ?: return
        val view = effectViewPtr ?: return
        val selLayer = o.sel_registerName("layer")
        val layer = send.msgSendPtr(view, selLayer) ?: return
        val selSetCornerRadius = o.sel_registerName("setCornerRadius:")
        send.msgSendVoidDouble(layer, selSetCornerRadius, if (maximized) 0.0 else 10.0)
    }

    /**
     * Hands window dragging to AppKit via -[NSWindow performWindowDragWithEvent:],
     * providing native macOS ProMotion dragging, Spaces switching, and Mission Control support.
     */
    fun startDrag(): Boolean {
        if (!DesktopPlatform.isMac) return false
        if (!installed.get() || windowPtr == null) return false
        if (isMainThread()) return startDragOnMainThread()
        dragStartedResult.set(false)
        if (!runOnMainThread(selStartDrag, waitUntilDone = true)) return false
        return dragStartedResult.get()
    }

    private fun startDragOnMainThread(): Boolean {
        val o = objc ?: return false
        val send = msgSend ?: return false
        val nsWindow = windowPtr ?: return false

        return runCatching {
            val nsAppClass = o.objc_getClass("NSApplication") ?: return false
            val selSharedApp = o.sel_registerName("sharedApplication")
            val app = send.msgSendPtr(nsAppClass, selSharedApp) ?: return false
            val selCurrentEvent = o.sel_registerName("currentEvent")
            val event = send.msgSendPtr(app, selCurrentEvent)
            if (event == null || event == Pointer.NULL) return false

            val selPerformDrag = o.sel_registerName("performWindowDragWithEvent:")
            send.msgSendVoidPtr(nsWindow, selPerformDrag, event)
            true
        }.getOrDefault(false)
    }

    /**
     * Activates the macOS application process and restores/orders the window to the front.
     * Called when the app is reopened from the macOS Dock, Spotlight, or system tray.
     */
    fun activateApp() {
        if (!DesktopPlatform.isMac) return
        if (isMainThread()) {
            runCatching { activateAppOnMainThread() }
        } else {
            if (!runOnMainThread(selActivateApp)) {
                DesktopTrackLog.log("DesktopMacFrame.activateApp: unable to dispatch to macOS main thread")
            }
        }
    }

    private fun activateAppOnMainThread() {
        val o = objc ?: return
        val send = msgSend ?: return
        val nsWindow = windowPtr ?: findAppKitWindow() ?: return

        runCatching {
            val nsAppClass = o.objc_getClass("NSApplication") ?: return
            val selSharedApp = o.sel_registerName("sharedApplication")
            val app = send.msgSendPtr(nsAppClass, selSharedApp) ?: return

            // 1. Activate application (bring app process to foreground over other applications)
            val selActivate = o.sel_registerName("activateIgnoringOtherApps:")
            send.msgSendVoidBool(app, selActivate, true)

            // 2. Unminimize window if miniaturized
            val selIsMiniaturized = o.sel_registerName("isMiniaturized")
            val isMini = send.msgSendBool(nsWindow, selIsMiniaturized) != 0.toByte()
            if (isMini) {
                val selDeminiaturize = o.sel_registerName("deminiaturize:")
                send.msgSendVoidPtr(nsWindow, selDeminiaturize, Pointer.NULL)
            }

            // 3. Make key and order front
            val selMakeKeyAndOrderFront = o.sel_registerName("makeKeyAndOrderFront:")
            send.msgSendVoidPtr(nsWindow, selMakeKeyAndOrderFront, Pointer.NULL)

            // 4. Invalidate window shadow so it redraws cleanly
            val selInvalidateShadow = o.sel_registerName("invalidateShadow")
            send.msgSendVoid(nsWindow, selInvalidateShadow)

            DesktopTrackLog.log("DesktopMacFrame: activateApp executed successfully on $nsWindow")
        }.onFailure {
            DesktopTrackLog.log("DesktopMacFrame.activateApp failed: ${it.message}")
        }
    }

    private var windowConfigured = false

    private fun applyDarkAppearance(nsWindow: Pointer, effectView: Pointer?) {
        val o = objc ?: return
        val send = msgSend ?: return
        runCatching {
            val nsAppearanceClass = o.objc_getClass("NSAppearance") ?: return
            val nsStringClass = o.objc_getClass("NSString") ?: return
            val selStringWithUtf8 = o.sel_registerName("stringWithUTF8String:")
            val selAppearanceNamed = o.sel_registerName("appearanceNamed:")
            val darkAquaStr = send.msgSendPtrStr(nsStringClass, selStringWithUtf8, "NSAppearanceNameDarkAqua") ?: return
            val darkAppearance = send.msgSendPtrPtr(nsAppearanceClass, selAppearanceNamed, darkAquaStr) ?: return

            val selSetAppearance = o.sel_registerName("setAppearance:")

            // 1. Enforce dark mode for the entire application process
            val nsAppClass = o.objc_getClass("NSApplication")
            if (nsAppClass != null) {
                val selSharedApp = o.sel_registerName("sharedApplication")
                val app = send.msgSendPtr(nsAppClass, selSharedApp)
                if (app != null && app != Pointer.NULL) {
                    send.msgSendVoidPtr(app, selSetAppearance, darkAppearance)
                }
            }

            // 2. Enforce dark mode on the window
            send.msgSendVoidPtr(nsWindow, selSetAppearance, darkAppearance)

            // 3. Enforce dark mode on the vibrancy view
            if (effectView != null && effectView != Pointer.NULL) {
                send.msgSendVoidPtr(effectView, selSetAppearance, darkAppearance)
            }
            DesktopTrackLog.log("DesktopMacFrame: enforced NSAppearanceNameDarkAqua")
        }.onFailure {
            DesktopTrackLog.log("DesktopMacFrame: failed to apply dark appearance: ${it.message}")
        }
    }

    private fun ensureWindowAndEffectView(o: LibObjC, send: ObjCMsgSend, nsWindow: Pointer): Pointer? {
        if (!windowConfigured) {
            val selSetOpaque = o.sel_registerName("setOpaque:")
            send.msgSendVoidBool(nsWindow, selSetOpaque, false)

            val nsColorClass = o.objc_getClass("NSColor")
            if (nsColorClass != null) {
                val selClearColor = o.sel_registerName("clearColor")
                val clearColor = send.msgSendPtr(nsColorClass, selClearColor)
                if (clearColor != null) {
                    val selSetBackgroundColor = o.sel_registerName("setBackgroundColor:")
                    send.msgSendVoidPtr(nsWindow, selSetBackgroundColor, clearColor)
                }
            }

            val selSetHasShadow = o.sel_registerName("setHasShadow:")
            send.msgSendVoidBool(nsWindow, selSetHasShadow, true)

            val selInvalidateShadow = o.sel_registerName("invalidateShadow")
            send.msgSendVoid(nsWindow, selInvalidateShadow)

            windowConfigured = true
        }

        effectViewPtr?.let { return it }

        val selContentView = o.sel_registerName("contentView")
        val contentView = send.msgSendPtr(nsWindow, selContentView) ?: run {
            DesktopTrackLog.log("DesktopMacFrame: contentView is null")
            return null
        }

        val selSuperview = o.sel_registerName("superview")
        val superview = send.msgSendPtr(contentView, selSuperview) ?: contentView

        val effectClass = o.objc_getClass("NSVisualEffectView") ?: run {
            DesktopTrackLog.log("DesktopMacFrame: NSVisualEffectView class not found")
            return null
        }
        val selAlloc = o.sel_registerName("alloc")
        val selInit = o.sel_registerName("init")
        val alloc = send.msgSendPtr(effectClass, selAlloc) ?: return null
        val view = send.msgSendPtr(alloc, selInit) ?: return null

        val selSetTranslates = o.sel_registerName("setTranslatesAutoresizingMaskIntoConstraints:")
        send.msgSendVoidBool(view, selSetTranslates, false)

        // NSVisualEffectBlendingModeBehindWindow = 0
        val selSetBlending = o.sel_registerName("setBlendingMode:")
        send.msgSendVoidLong(view, selSetBlending, 0L)

        // NSVisualEffectStateActive = 1
        val selSetState = o.sel_registerName("setState:")
        send.msgSendVoidLong(view, selSetState, 1L)

        // Mask corners to match Compose's 10.dp rounded corners
        val selSetWantsLayer = o.sel_registerName("setWantsLayer:")
        send.msgSendVoidBool(view, selSetWantsLayer, true)
        val selLayer = o.sel_registerName("layer")
        val layer = send.msgSendPtr(view, selLayer)
        if (layer != null && layer != Pointer.NULL) {
            val selSetCornerRadius = o.sel_registerName("setCornerRadius:")
            val selSetMasksToBounds = o.sel_registerName("setMasksToBounds:")
            val radius = if (currentMaximized || DesktopWindowMode.maximized.value) 0.0 else 10.0
            send.msgSendVoidDouble(layer, selSetCornerRadius, radius)
            send.msgSendVoidBool(layer, selSetMasksToBounds, true)
        }

        // Add behind AWTView (in superview if available, else below contentView)
        val selAddSubview = o.sel_registerName("addSubview:positioned:relativeTo:")
        if (superview != contentView) {
            send.msgSendVoidPtrLongPtr(superview, selAddSubview, view, -1L, contentView)
        } else {
            send.msgSendVoidPtrLongPtr(contentView, selAddSubview, view, -1L, null)
        }

        pinConstraints(view, contentView)

        effectViewPtr = view
        applyDarkAppearance(nsWindow, view)
        return view
    }

    private fun applyNativeBackdropOnMainThread(nativeKind: Int): Boolean {
        val o = objc ?: return false
        val send = msgSend ?: return false
        val nsWindow = windowPtr ?: return false

        val effectView = ensureWindowAndEffectView(o, send, nsWindow) ?: return false

        val selSetHidden = o.sel_registerName("setHidden:")
        val selSetMaterial = o.sel_registerName("setMaterial:")

        if (nativeKind == 0) { // OFF
            send.msgSendVoidBool(effectView, selSetHidden, true)
            DesktopTrackLog.log("DesktopMacFrame: backdrop set to OFF (hidden=true)")
        } else {
            // macOS Materials:
            // MICA (2) -> NSVisualEffectMaterialSidebar (7)
            // ACRYLIC (3) -> NSVisualEffectMaterialHUDWindow (13)
            val material = if (nativeKind == 2) 7L else 13L
            send.msgSendVoidLong(effectView, selSetMaterial, material)
            send.msgSendVoidBool(effectView, selSetHidden, false)
            DesktopTrackLog.log("DesktopMacFrame: backdrop applied material $material (nativeKind $nativeKind)")
        }
        return true
    }

    private fun pinConstraints(view: Pointer, target: Pointer) {
        val o = objc ?: return
        val send = msgSend ?: return

        val selLeading = o.sel_registerName("leadingAnchor")
        val selTrailing = o.sel_registerName("trailingAnchor")
        val selTop = o.sel_registerName("topAnchor")
        val selBottom = o.sel_registerName("bottomAnchor")
        val selConstraintEqualTo = o.sel_registerName("constraintEqualToAnchor:")
        val selSetActive = o.sel_registerName("setActive:")

        listOf(selLeading, selTrailing, selTop, selBottom).forEach { anchorSel ->
            val vAnchor = send.msgSendPtr(view, anchorSel) ?: return@forEach
            val tAnchor = send.msgSendPtr(target, anchorSel) ?: return@forEach
            val constraint = send.msgSendPtrPtr(vAnchor, selConstraintEqualTo, tAnchor) ?: return@forEach
            send.msgSendVoidBool(constraint, selSetActive, true)
        }
    }
}
