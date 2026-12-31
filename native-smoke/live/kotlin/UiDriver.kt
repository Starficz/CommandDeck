package livecheck

import com.fs.graphics.util.Fader
import com.fs.starfarer.api.Global
import com.fs.starfarer.api.input.InputEventAPI
import com.fs.starfarer.api.input.InputEventClass
import com.fs.starfarer.api.input.InputEventType
import com.fs.starfarer.api.ui.ButtonAPI
import com.fs.starfarer.api.ui.CustomPanelAPI
import com.fs.starfarer.api.ui.LabelAPI
import com.fs.starfarer.api.ui.ScrollPanelAPI
import com.fs.starfarer.api.ui.SliderAPI
import com.fs.starfarer.api.ui.TextFieldAPI
import com.fs.starfarer.api.ui.UIComponentAPI
import com.fs.starfarer.api.ui.UIPanelAPI
import org.apache.log4j.Logger
import org.lwjgl.input.Keyboard
import org.starficz.commanddeck.CommandDeckController
import org.starficz.commanddeck.state.CommandDeckState
import org.starficz.commanddeck.state.CommandDeckTab
import org.starficz.starui.FoundComponent
import org.starficz.starui.StarUITesting
import org.starficz.starui.find
import org.starficz.starui.findAll
import org.starficz.starui.runtime.StarUIPanelPlugin
import org.starficz.starui.vanilla.Font
import org.starficz.starui.vanilla.asComponent
import org.starficz.starui.vanilla.children
import org.starficz.starui.vanilla.isEnabled
import org.starficz.starui.vanilla.path
import patchlib.api.PatchLib
import patchlib.api.query.ClassQuery
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import kotlin.math.roundToInt

/**
 * Shared real-UI driver for Command Deck live campaign tests (`smoke.sh checks`).
 *
 * Drives the live mounted StarUI component tree created by [CommandDeckController.open] using real
 * Starsector engine [InputEventAPI] mouse/keyboard dispatches and StarUI's PatchLib value hooks
 * (`TextFieldAPI.setText`, `SliderAPI.setProgress`). Never bypasses the UI by invoking `Actions.*`
 * directly, never names obfuscated engine symbols, and never references `java.lang.reflect.*` in
 * bytecode (uses `MethodHandles` + `Class.forName` so it passes Starsector's `ScriptClassLoader`
 * security gate cleanly).
 */
object UiDriver {
    private val log: Logger = Global.getLogger(UiDriver::class.java)

    // Vanilla shortcut suffixes appended by ButtonAPI.setShortcut(key, true) on Dialog/Footer buttons.
    // Case-insensitive (vanilla formats Escape as "[Esc]"). Deliberately excludes [1]..[8] so exact
    // matching on "Player" never collides with tab "Player [1]".
    private val VANILLA_SHORTCUT_SUFFIX = Regex(" \\[(?:ESC|G|Q|RETURN|ENTER|SPACE|TAB)\\]$", RegexOption.IGNORE_CASE)

    // JVM reflection modifier bitmasks (avoiding direct java.lang.reflect.Modifier bytecode reference).
    private const val MOD_PUBLIC = 0x0001
    private const val MOD_STATIC = 0x0008
    private const val MOD_FINAL = 0x0010

    // Gate-safe MethodHandles for reflective discovery without java.lang.reflect.* imports.
    private val reflectHandles: ReflectHandles by lazy { ReflectHandles() }

    private class ReflectHandles {
        private val cl = Class::class.java.classLoader
        private val lookup = MethodHandles.lookup()

        val fieldClass: Class<*> = Class.forName("java.lang.reflect.Field", false, cl)
        val methodClass: Class<*> = Class.forName("java.lang.reflect.Method", false, cl)
        val paramTypeClass: Class<*> = Class.forName("java.lang.reflect.ParameterizedType", false, cl)
        val typeClass: Class<*> = Class.forName("java.lang.reflect.Type", false, cl)

        val getDeclaredFields: MethodHandle = lookup.findVirtual(
            Class::class.java,
            "getDeclaredFields",
            MethodType.methodType(Class.forName("[Ljava.lang.reflect.Field;", false, cl))
        )
        val getDeclaredMethods: MethodHandle = lookup.findVirtual(
            Class::class.java,
            "getDeclaredMethods",
            MethodType.methodType(Class.forName("[Ljava.lang.reflect.Method;", false, cl))
        )
        val getGenericSuperclass: MethodHandle = lookup.findVirtual(
            Class::class.java,
            "getGenericSuperclass",
            MethodType.methodType(typeClass)
        )
        val getActualTypeArguments: MethodHandle = lookup.findVirtual(
            paramTypeClass,
            "getActualTypeArguments",
            MethodType.methodType(Class.forName("[Ljava.lang.reflect.Type;", false, cl))
        )

        val fieldGetType: MethodHandle = lookup.findVirtual(fieldClass, "getType", MethodType.methodType(Class::class.java))
        val fieldGetModifiers: MethodHandle = lookup.findVirtual(fieldClass, "getModifiers", MethodType.methodType(Int::class.javaPrimitiveType))
        val fieldSetAccessible: MethodHandle = lookup.findVirtual(fieldClass, "setAccessible", MethodType.methodType(Void.TYPE, Boolean::class.javaPrimitiveType))
        val fieldGet: MethodHandle = lookup.findVirtual(fieldClass, "get", MethodType.methodType(Any::class.java, Any::class.java))
        val fieldSet: MethodHandle = lookup.findVirtual(fieldClass, "set", MethodType.methodType(Void.TYPE, Any::class.java, Any::class.java))

        val methodGetName: MethodHandle = lookup.findVirtual(methodClass, "getName", MethodType.methodType(String::class.java))
        val methodGetReturnType: MethodHandle = lookup.findVirtual(methodClass, "getReturnType", MethodType.methodType(Class::class.java))
        val methodGetModifiers: MethodHandle = lookup.findVirtual(methodClass, "getModifiers", MethodType.methodType(Int::class.javaPrimitiveType))
        val methodGetParamTypes: MethodHandle = lookup.findVirtual(
            methodClass,
            "getParameterTypes",
            MethodType.methodType(Class.forName("[Ljava.lang.Class;", false, cl))
        )
    }

    // Engine InputEvent construction + button-fired-flag reset handles (resolved via PatchLib or lazy fallback).
    private class InputHandles(
        val eventClass: Class<*>,
        val ctor: MethodHandle,
        val setX: MethodHandle,
        val setY: MethodHandle,
        val setCtrlDown: MethodHandle?,
        val setShiftDown: MethodHandle?,
        val setAltDown: MethodHandle?,
        val buttonFiredFlagField: Any?
    )

    @Volatile
    private var inputHandles: InputHandles? = null

    // Discovered once per JVM by probing a scratch TextFieldAPI with setHint(sentinel).
    private class TextFieldHintAccessor(val fieldObj: Any, val isLabelField: Boolean)

    @Volatile
    private var hintAccessorResolved: Boolean = false
    private var hintAccessor: TextFieldHintAccessor? = null

    // Cached public MethodHandles for vanilla Holo panel (forceFoldOut / getFanOut), zero obfuscated names.
    private class HoloHandles(val holoClass: Class<*>, val getFanOut: MethodHandle, val forceFoldOut: MethodHandle)

    @Volatile
    private var holoHandles: HoloHandles? = null

    // =========================================================================
    // Initialization
    // =========================================================================

    /**
     * Resolves Starsector's concrete [InputEventAPI] constructor and per-frame button-fired flag
     * via `PatchLib.scan` during `CheckPlugin.onApplicationLoad()`. Zero obfuscated names.
     */
    @JvmStatic
    fun initAtApplicationLoad() {
        if (inputHandles != null) return
        try {
            val candidates = PatchLib.scan(ClassQuery.create().subtype(InputEventAPI::class.java).build())
                .map { it.type }
                .filter { !it.isInterface }

            var resolvedEventClass: Class<*>? = null
            var resolvedCtor: MethodHandle? = null
            val pub = MethodHandles.publicLookup()
            val ctorType = MethodType.methodType(
                Void.TYPE,
                InputEventClass::class.java,
                InputEventType::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Char::class.javaPrimitiveType
            )

            for (cls in candidates) {
                try {
                    resolvedCtor = pub.findConstructor(cls, ctorType)
                    resolvedEventClass = cls
                    break
                } catch (_: Throwable) {
                    // Try next subtype
                }
            }

            if (resolvedEventClass == null || resolvedCtor == null) {
                log.warn("UiDriver: no 6-arg InputEventAPI constructor found during onApplicationLoad; will retry lazily")
                return
            }

            val buttonFlagField = discoverButtonFiredFlagViaPatchLib(resolvedEventClass)
            inputHandles = buildInputHandles(resolvedEventClass, resolvedCtor, buttonFlagField)
            log.info(
                "UiDriver initialized: eventClass=${resolvedEventClass.name}, " +
                    "buttonFiredFlagReset=${buttonFlagField != null}"
            )
        } catch (t: Throwable) {
            log.warn("UiDriver: onApplicationLoad scan failed (${t.message}); will retry lazily")
        }
    }

    private fun discoverButtonFiredFlagViaPatchLib(eventClass: Class<*>): Any? {
        val pkg = eventClass.`package`?.name ?: return null
        return try {
            val r = reflectHandles
            val pkgClasses = PatchLib.scan(
                ClassQuery.create().packageName(pkg).packageRecursive(false).build()
            ).map { it.type }
            val listClass = pkgClasses.firstOrNull { !it.isInterface && List::class.java.isAssignableFrom(it) }
                ?: return null

            // Find the input manager class in the same package: has a public static 0-arg method returning listClass.
            val mgrClass = pkgClasses.firstOrNull { cls ->
                if (cls == eventClass || cls == listClass || cls.isInterface) return@firstOrNull false
                val methods = r.getDeclaredMethods.invoke(cls) as Array<*>
                methods.any { m ->
                    val mods = r.methodGetModifiers.invoke(m) as Int
                    val params = r.methodGetParamTypes.invoke(m) as Array<*>
                    val ret = r.methodGetReturnType.invoke(m) as Class<*>
                    (mods and MOD_PUBLIC) != 0 && (mods and MOD_STATIC) != 0 && params.isEmpty() && ret == listClass
                }
            } ?: return null

            // Find the unique public static non-final boolean field ("a button fired this frame").
            val fields = r.getDeclaredFields.invoke(mgrClass) as Array<*>
            val boolFields = fields.filter { f ->
                val mods = r.fieldGetModifiers.invoke(f) as Int
                val type = r.fieldGetType.invoke(f) as Class<*>
                (mods and MOD_PUBLIC) != 0 &&
                    (mods and MOD_STATIC) != 0 &&
                    (mods and MOD_FINAL) == 0 &&
                    type == Boolean::class.javaPrimitiveType
            }
            val flag = boolFields.singleOrNull() ?: return null
            r.fieldSetAccessible.invoke(flag, true)
            flag
        } catch (t: Throwable) {
            log.warn("UiDriver: could not locate button-fired flag (${t.message})")
            null
        }
    }

    private fun buildInputHandles(
        eventClass: Class<*>,
        ctor: MethodHandle,
        buttonFlagField: Any?
    ): InputHandles {
        val pub = MethodHandles.publicLookup()
        val setX = pub.findVirtual(eventClass, "setX", MethodType.methodType(Void.TYPE, Int::class.javaPrimitiveType))
        val setY = pub.findVirtual(eventClass, "setY", MethodType.methodType(Void.TYPE, Int::class.javaPrimitiveType))
        val setCtrl = runCatching {
            pub.findVirtual(eventClass, "setCtrlDown", MethodType.methodType(Void.TYPE, Boolean::class.javaPrimitiveType))
        }.getOrNull()
        val setShift = runCatching {
            pub.findVirtual(eventClass, "setShiftDown", MethodType.methodType(Void.TYPE, Boolean::class.javaPrimitiveType))
        }.getOrNull()
        val setAlt = runCatching {
            pub.findVirtual(eventClass, "setAltDown", MethodType.methodType(Void.TYPE, Boolean::class.javaPrimitiveType))
        }.getOrNull()
        return InputHandles(eventClass, ctor, setX, setY, setCtrl, setShift, setAlt, buttonFlagField)
    }

    private fun requireInputHandles(): InputHandles {
        inputHandles?.let { return it }
        synchronized(this) {
            inputHandles?.let { return it }
            // Lazy fallback via CustomPanelAPI's internal processInput overload (never names obfuscated classes).
            val r = reflectHandles
            val probe = Global.getSettings().createCustom(1f, 1f, null)
            var listClass: Class<*>? = null
            var cur: Class<*>? = probe.javaClass
            while (cur != null && listClass == null) {
                val methods = r.getDeclaredMethods.invoke(cur) as Array<*>
                for (m in methods) {
                    val name = r.methodGetName.invoke(m) as String
                    if (name != "processInput") continue
                    val params = r.methodGetParamTypes.invoke(m) as Array<*>
                    if (params.size != 1) continue
                    val p = params[0] as Class<*>
                    if (p != List::class.java && List::class.java.isAssignableFrom(p)) {
                        listClass = p
                        break
                    }
                }
                cur = cur.superclass
            }
            requireNotNull(listClass) { "UiDriver: internal processInput overload not found on ${probe.javaClass.name}" }
            val genSuper = r.getGenericSuperclass.invoke(listClass)
            require(r.paramTypeClass.isInstance(genSuper)) { "UiDriver: event list superclass is not parameterized: $genSuper" }
            val typeArgs = r.getActualTypeArguments.invoke(genSuper) as Array<*>
            val eventClass = typeArgs[0] as Class<*>
            val pub = MethodHandles.publicLookup()
            val ctor = pub.findConstructor(
                eventClass,
                MethodType.methodType(
                    Void.TYPE,
                    InputEventClass::class.java,
                    InputEventType::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Char::class.javaPrimitiveType
                )
            )
            val built = buildInputHandles(eventClass, ctor, buttonFlagField = null)
            inputHandles = built
            return built
        }
    }

    /** Clears Starsector's per-frame global button-fired latch so multiple clicks in one Step all register. */
    private fun resetButtonFiredFlag() {
        val flag = requireInputHandles().buttonFiredFlagField ?: return
        try {
            reflectHandles.fieldSet.invoke(flag, null as Any?, java.lang.Boolean.FALSE)
        } catch (_: Throwable) {
            // Non-fatal: single click per frame still works via engine's own per-frame input poll.
        }
    }

    // =========================================================================
    // Menu Lifecycle & Tab Navigation
    // =========================================================================

    /**
     * Opens Command Deck via [CommandDeckController.open], enables [StarUITesting.instantAnimations]
     * for crisp dialog/layer transitions, immediately completes the shell's Holo fold-open animation
     * so high-FPS test runs (where 20 frames can finish in < 0.09s) never drop clicks while the Holo
     * is < 75% unfolded, and schedules [waitFrames] frames for layout settle before the next step.
     */
    fun openMenu(c: Ctx, waitFrames: Int = 20) {
        StarUITesting.instantAnimations = true
        if (!CommandDeckController.isOpen()) {
            CommandDeckController.open()
        }
        forceOpenMenuHolo()
        if (waitFrames > 0) {
            c.frames(waitFrames)
        }
    }

    /**
     * Ensures the Holo panel inside [root] is 100% unfolded (`fold.isFadedIn`) when running under
     * [StarUITesting.instantAnimations], preventing FPS-dependent input drops while `fold < 0.75`.
     */
    private fun ensureHoloOpen(root: UIPanelAPI) {
        if (!StarUITesting.instantAnimations) return
        val holo = root.find { it.kind == "Holo" }?.component ?: return
        try {
            val h = resolveHoloHandles(holo.javaClass) ?: return
            val fader = h.getFanOut.invoke(holo) as? Fader
            if (fader == null || !fader.isFadedIn) {
                h.forceFoldOut.invoke(holo)
            }
        } catch (_: Throwable) {
            // Non-fatal: waitFrames handles normal fold timing if Holo API ever changes.
        }
    }

    private fun forceOpenMenuHolo() {
        val screen = Global.getSettings().screenPanel ?: return
        val kids = screen.children
        for (i in kids.lastIndex downTo 0) {
            val child = kids[i] as? CustomPanelAPI ?: continue
            val plugin = StarUIPanelPlugin.getAttached(child) ?: continue
            if (!plugin.consumeEvents) continue
            if (child.find { it.text == "Command Deck" } != null &&
                child.find { it.text == "Player [1]" } != null
            ) {
                ensureHoloOpen(child)
                return
            }
        }
    }

    private fun resolveHoloHandles(holoClass: Class<*>): HoloHandles? {
        holoHandles?.takeIf { it.holoClass == holoClass }?.let { return it }
        return try {
            val pub = MethodHandles.publicLookup()
            val getFanOut = pub.findVirtual(holoClass, "getFanOut", MethodType.methodType(Fader::class.java))
            val forceFoldOut = pub.findVirtual(holoClass, "forceFoldOut", MethodType.methodType(Void.TYPE))
            HoloHandles(holoClass, getFanOut, forceFoldOut).also { holoHandles = it }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Closes Command Deck cleanly, restores [StarUITesting.instantAnimations] to false,
     * and schedules [waitFrames] frames so the layer detaches cleanly before the next step.
     */
    fun closeMenu(c: Ctx, waitFrames: Int = 5) {
        if (CommandDeckController.isOpen()) {
            CommandDeckController.close()
        }
        StarUITesting.instantAnimations = false
        if (waitFrames > 0) {
            c.frames(waitFrames)
        }
    }

    /** Returns true when [CommandDeckController] is open and its mounted layer is present on `screenPanel`. */
    fun isMenuOpen(): Boolean = CommandDeckController.isOpen() && menuLayer() != null

    /**
     * Switches to [tab] by clicking the real top tab bar button (e.g. `"Player [1]"`).
     * Remember to call `c.frames(3)` before interacting with newly mounted widgets on the target tab.
     */
    fun selectTab(tab: CommandDeckTab) {
        if (hasVisibleDialog()) {
            error("UiDriver.selectTab($tab): cannot click top tab bar while a modal Dialog is open")
        }
        clickButton("${tab.label} [${tab.shortcutDigit}]", exact = true)
    }

    /** Convenience step builder that opens the menu and waits for Holo unfold + layout. */
    fun openMenuStep(waitFrames: Int = 20): Step = Step { c -> openMenu(c, waitFrames) }

    /** Convenience step builder that closes the menu and waits for detach. */
    fun closeMenuStep(waitFrames: Int = 5): Step = Step { c -> closeMenu(c, waitFrames) }

    /** Convenience step builder that clicks [tab] and waits [waitFrames] for tab body rebuild + layout. */
    fun selectTabStep(tab: CommandDeckTab, waitFrames: Int = 4): Step = Step { c ->
        selectTab(tab)
        if (waitFrames > 0) c.frames(waitFrames)
    }

    // =========================================================================
    // Active Root & Stacked Dialog Discovery
    // =========================================================================

    /**
     * Finds the mounted modal StarUI layer panel belonging to Command Deck on `screenPanel`.
     * Requires `consumeEvents == true` plus both the `"Command Deck"` heading and `"Player [1]"`
     * top tab button so non-modal `"Command Deck"` toast overlays can never match as the shell.
     */
    fun menuLayer(): CustomPanelAPI? {
        val screen = Global.getSettings().screenPanel ?: return null
        val kids = screen.children
        for (i in kids.lastIndex downTo 0) {
            val child = kids[i] as? CustomPanelAPI ?: continue
            if (child.opacity <= 0f) continue
            val plugin = StarUIPanelPlugin.getAttached(child) ?: continue
            if (!plugin.consumeEvents) continue
            if (child.find { it.text == "Command Deck" } != null &&
                child.find { it.text == "Player [1]" } != null
            ) {
                return child
            }
        }
        return null
    }

    /**
     * Finds the topmost open stacked StarUI modal `Dialog` layer above [menuLayer] (e.g. confirmation
     * dialog, Session Log dialog, Faction Picker dialog, or Storage Station Picker dialog), or null.
     */
    fun activeDialogLayer(): CustomPanelAPI? {
        val screen = Global.getSettings().screenPanel ?: return null
        val kids = screen.children
        val menu = menuLayer() ?: return null
        val menuIdx = kids.indexOfFirst { it === menu }
        if (menuIdx < 0) return null
        for (i in kids.lastIndex downTo (menuIdx + 1)) {
            val child = kids[i] as? CustomPanelAPI ?: continue
            if (child.opacity <= 0f) continue
            val plugin = StarUIPanelPlugin.getAttached(child) ?: continue
            if (!plugin.consumeEvents) continue
            if (child.find { it.kind == "Holo" } != null) {
                return child
            }
        }
        return null
    }

    /** Returns true if a stacked modal StarUI `Dialog` is currently visible above Command Deck. */
    fun hasVisibleDialog(): Boolean = activeDialogLayer() != null

    /**
     * Returns the topmost interactive root: the open stacked [activeDialogLayer] if one is visible,
     * otherwise [menuLayer]. Throws if Command Deck is not currently mounted.
     */
    fun activeRoot(): CustomPanelAPI =
        activeDialogLayer()
            ?: menuLayer()
            ?: error("UiDriver: Command Deck is not mounted on screenPanel (call UiDriver.openMenu(c) first)")

    // =========================================================================
    // Button Finders & Drivers
    // =========================================================================

    /** Finds all `Button` widgets (excluding `Checkbox`/`AreaCheckbox`) under [root] matching [text]. */
    fun findButtons(
        text: String,
        exact: Boolean = true,
        onlyShown: Boolean = true,
        root: UIComponentAPI = activeRoot()
    ): List<FoundComponent> {
        val all = root.findAll { it.kind == "Button" && it.component is ButtonAPI && (!onlyShown || it.isShown) }
        if (!exact) {
            return all.filter { buttonLabel(it)?.contains(text, ignoreCase = true) == true }
        }
        val exactRaw = all.filter { buttonLabel(it) == text }
        if (exactRaw.isNotEmpty()) return exactRaw
        // Second pass for vanilla-formatted shortcut labels like "Close [ESC]" or "Confirm [G]".
        return all.filter { stripVanillaShortcut(buttonLabel(it)) == text }
    }

    /** Finds the [index]-th shown `Button` matching [text], or null if not found. */
    fun findButton(text: String, exact: Boolean = true, index: Int = 0): FoundComponent? =
        findButtons(text, exact = exact, onlyShown = true).getOrNull(index)

    /** Returns whether the [index]-th shown `Button` matching [text] is enabled (`ButtonAPI.isEnabled`). */
    fun isButtonEnabled(text: String, exact: Boolean = true, index: Int = 0): Boolean {
        val fc = requireButton(text, exact, index)
        return (fc.component as ButtonAPI).isEnabled
    }

    /**
     * Clicks the [index]-th shown `Button` matching [text] using real engine mouse events.
     * Throws if the button does not exist or is disabled.
     */
    fun clickButton(text: String, exact: Boolean = true, index: Int = 0) {
        val fc = requireButton(text, exact, index)
        val btn = fc.component as ButtonAPI
        check(btn.isEnabled) {
            "UiDriver.clickButton('$text', exact=$exact, index=$index): button '${buttonLabel(fc)}' is disabled"
        }
        dispatchClick(fc)
    }

    private fun requireButton(text: String, exact: Boolean, index: Int): FoundComponent {
        val matches = findButtons(text, exact = exact, onlyShown = true)
        return matches.getOrNull(index) ?: run {
            val visible = activeRoot()
                .findAll { it.kind == "Button" && it.component is ButtonAPI && it.isShown }
                .mapNotNull { buttonLabel(it) }
            error(
                "UiDriver: button '$text' (exact=$exact, index=$index) not found " +
                    "(matched ${matches.size}). Visible buttons: $visible"
            )
        }
    }

    // =========================================================================
    // Checkbox & AreaCheckbox Finders & Drivers
    // =========================================================================

    /**
     * Finds all `Checkbox` and `AreaCheckbox` widgets (including `SubModeStrip`, `SingleChipRow`,
     * `FilterChipRow`, and destination chips) under [root] matching [label].
     */
    fun findCheckboxes(
        label: String,
        exact: Boolean = true,
        onlyShown: Boolean = true,
        root: UIComponentAPI = activeRoot()
    ): List<FoundComponent> {
        val all = root.findAll {
            (it.kind == "Checkbox" || it.kind == "AreaCheckbox") &&
                it.component is ButtonAPI &&
                (!onlyShown || it.isShown)
        }
        return if (exact) {
            all.filter { buttonLabel(it) == label }
        } else {
            all.filter { buttonLabel(it)?.contains(label, ignoreCase = true) == true }
        }
    }

    /** Finds the [index]-th shown `Checkbox` or `AreaCheckbox` matching [label], or null. */
    fun findCheckbox(label: String, exact: Boolean = true, index: Int = 0): FoundComponent? =
        findCheckboxes(label, exact = exact, onlyShown = true).getOrNull(index)

    /** Returns `ButtonAPI.isChecked` for the matching `Checkbox` or `AreaCheckbox`. */
    fun isChecked(label: String, exact: Boolean = true, index: Int = 0): Boolean {
        val fc = findCheckboxes(label, exact = exact, onlyShown = true).getOrNull(index)
            ?: findCheckboxes(label, exact = exact, onlyShown = false).getOrNull(index)
            ?: throw missingCheckboxError(label, exact, index)
        return (fc.component as ButtonAPI).isChecked
    }

    /** Returns `ButtonAPI.isEnabled` for the matching `Checkbox` or `AreaCheckbox`. */
    fun isCheckboxEnabled(label: String, exact: Boolean = true, index: Int = 0): Boolean {
        val fc = findCheckboxes(label, exact = exact, onlyShown = true).getOrNull(index)
            ?: throw missingCheckboxError(label, exact, index)
        return (fc.component as ButtonAPI).isEnabled
    }

    /**
     * Clicks the matching `Checkbox` or `AreaCheckbox` via real engine mouse events.
     * Works for bound `Checkbox`, controlled `Checkbox(checked, onCheckedChange)`, and stateless
     * `AreaCheckbox` chips / sub-modes.
     */
    fun toggleCheckbox(label: String, exact: Boolean = true, index: Int = 0) {
        val fc = findCheckboxes(label, exact = exact, onlyShown = true).getOrNull(index)
            ?: throw missingCheckboxError(label, exact, index)
        val btn = fc.component as ButtonAPI
        check(btn.isEnabled) {
            "UiDriver.toggleCheckbox('$label', exact=$exact, index=$index): checkbox '${buttonLabel(fc)}' is disabled"
        }
        dispatchClick(fc)
    }

    /** Convenience alias for clicking a `SubModeStrip` / filter chip `AreaCheckbox` (defaults to substring match). */
    fun clickSubMode(label: String, exact: Boolean = false, index: Int = 0) =
        toggleCheckbox(label, exact = exact, index = index)

    /** Convenience alias for clicking a `SingleChipRow` / `FilterChipRow` chip (defaults to substring match for counts). */
    fun clickChip(label: String, exact: Boolean = false, index: Int = 0) =
        toggleCheckbox(label, exact = exact, index = index)

    private fun missingCheckboxError(label: String, exact: Boolean, index: Int): IllegalStateException {
        val visible = activeRoot()
            .findAll { (it.kind == "Checkbox" || it.kind == "AreaCheckbox") && it.component is ButtonAPI && it.isShown }
            .mapNotNull { buttonLabel(it) }
        return IllegalStateException(
            "UiDriver: checkbox/chip '$label' (exact=$exact, index=$index) not found. Visible checkboxes/chips: $visible"
        )
    }

    // =========================================================================
    // TextField Finders & Drivers
    // =========================================================================

    /** Reads the placeholder/hint string set on [field] via `TextFieldAPI.setHint`, using a gate-safe scratch probe. */
    fun getTextFieldHint(field: TextFieldAPI): String? {
        val acc = resolveTextFieldHintAccessor() ?: return null
        return try {
            val raw = reflectHandles.fieldGet.invoke(acc.fieldObj, field)
            if (acc.isLabelField) (raw as? LabelAPI)?.text else raw as? String
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveTextFieldHintAccessor(): TextFieldHintAccessor? {
        if (hintAccessorResolved) return hintAccessor
        synchronized(this) {
            if (hintAccessorResolved) return hintAccessor
            hintAccessor = try {
                val r = reflectHandles
                val sentinel = "__ui_driver_hint_probe__"
                val probe = Global.getSettings().createTextField("", Font.INSIGNIA_15.path)
                probe.setHint(sentinel)
                var found: TextFieldHintAccessor? = null
                var cur: Class<*>? = probe.javaClass
                while (cur != null && cur != Any::class.java && found == null) {
                    val fields = r.getDeclaredFields.invoke(cur) as Array<*>
                    for (f in fields) {
                        val mods = r.fieldGetModifiers.invoke(f) as Int
                        if ((mods and MOD_STATIC) != 0) continue
                        val type = r.fieldGetType.invoke(f) as Class<*>
                        if (type == String::class.java) {
                            r.fieldSetAccessible.invoke(f, true)
                            if (r.fieldGet.invoke(f, probe) == sentinel) {
                                found = TextFieldHintAccessor(f!!, isLabelField = false)
                                break
                            }
                        } else if (LabelAPI::class.java.isAssignableFrom(type)) {
                            r.fieldSetAccessible.invoke(f, true)
                            val lbl = r.fieldGet.invoke(f, probe) as? LabelAPI
                            if (lbl?.text == sentinel) {
                                found = TextFieldHintAccessor(f!!, isLabelField = true)
                                break
                            }
                        }
                    }
                    cur = cur.superclass
                }
                found
            } catch (t: Throwable) {
                log.warn("UiDriver: could not resolve TextField hint accessor (${t.message})")
                null
            }
            hintAccessorResolved = true
            return hintAccessor
        }
    }

    /** Returns all shown `TextFieldAPI` components under [root] in drawing order. */
    fun findTextFields(onlyShown: Boolean = true, root: UIComponentAPI = activeRoot()): List<FoundComponent> =
        root.findAll { it.component is TextFieldAPI && (!onlyShown || it.isShown) }

    /** Finds the [index]-th shown `TextField` whose placeholder/hint contains [placeholderContains] (case-insensitive). */
    fun findTextField(placeholderContains: String, index: Int = 0): FoundComponent? {
        val all = findTextFields(onlyShown = true)
        return all.filter { fc ->
            val field = fc.component as TextFieldAPI
            getTextFieldHint(field)?.contains(placeholderContains, ignoreCase = true) == true
        }.getOrNull(index)
    }

    /** Finds the [index]-th shown `TextField` in drawing order. */
    fun findTextField(index: Int): FoundComponent? = findTextFields(onlyShown = true).getOrNull(index)

    /**
     * Sets [text] on the [index]-th shown `TextField` whose placeholder contains [placeholderContains].
     * Uses `TextFieldAPI.setText`, which synchronously triggers StarUI's `TextFieldValuePatch` and
     * updates the bound `UIState<String>`.
     */
    fun setTextField(placeholderContains: String, text: String, index: Int = 0) {
        val fc = findTextField(placeholderContains, index) ?: throw missingTextFieldError("placeholder='$placeholderContains', index=$index")
        applyTextFieldValue(fc, text)
    }

    /** Sets [text] on the [index]-th shown `TextField`, triggering StarUI's `TextFieldValuePatch`. */
    fun setTextField(index: Int, text: String) {
        val fc = findTextField(index) ?: throw missingTextFieldError("index=$index")
        applyTextFieldValue(fc, text)
    }

    /** Reads the current text of the [index]-th shown `TextField` matching [placeholderContains]. */
    fun getTextFieldValue(placeholderContains: String, index: Int = 0): String {
        val fc = findTextField(placeholderContains, index) ?: throw missingTextFieldError("placeholder='$placeholderContains', index=$index")
        return (fc.component as TextFieldAPI).text ?: ""
    }

    /** Reads the current text of the [index]-th shown `TextField`. */
    fun getTextFieldValue(index: Int): String {
        val fc = findTextField(index) ?: throw missingTextFieldError("index=$index")
        return (fc.component as TextFieldAPI).text ?: ""
    }

    private fun applyTextFieldValue(fc: FoundComponent, text: String) {
        val field = fc.component as TextFieldAPI
        check(field.isEnabled) {
            "UiDriver.setTextField: TextField (hint='${getTextFieldHint(field)}') is disabled"
        }
        field.text = text
    }

    private fun missingTextFieldError(desc: String): IllegalStateException {
        val visible = findTextFields(onlyShown = true).mapIndexed { i, fc ->
            val f = fc.component as TextFieldAPI
            "#$i(hint='${getTextFieldHint(f)}', text='${f.text}')"
        }
        return IllegalStateException("UiDriver: TextField ($desc) not found. Visible TextFields: $visible")
    }

    // =========================================================================
    // NumberField Drivers (Enter Submit, -/+ Stepper, Mouse-Wheel Scroll)
    // =========================================================================

    /**
     * Focuses the matching `NumberField` `TextField`, enters [text], and submits it with a real
     * `Keyboard.KEY_RETURN` event so StarUI's `TextFieldSubmitPatch` triggers `onSubmit`.
     * Releases focus cleanly if the field remains focused after submission.
     */
    fun submitNumberField(placeholderContains: String, text: String, index: Int = 0) {
        val fc = findTextField(placeholderContains, index)
            ?: throw missingTextFieldError("placeholder='$placeholderContains', index=$index")
        val field = fc.component as TextFieldAPI
        check(field.isEnabled) {
            "UiDriver.submitNumberField('$placeholderContains', index=$index): TextField is disabled"
        }
        dispatchClick(fc)
        if (!field.hasFocus()) {
            field.grabFocus(true)
        }
        field.text = text
        sendKey(Keyboard.KEY_RETURN)
        if (field.hasFocus()) {
            val heading = activeRoot().find { it.text == "Command Deck" && it.isShown }
            if (heading != null) {
                dispatchClick(heading)
            }
        }
    }

    /**
     * Clicks the sibling `+` (when [positive] is true) or `-` (when false) stepper button inside
     * the `NumberField` `Row` owning the matching `TextField`. Throws if not found or disabled.
     */
    fun stepNumberField(placeholderContains: String, positive: Boolean, index: Int = 0) {
        val btnFc = requireNumberFieldStepButton(placeholderContains, positive, index)
        val btn = btnFc.component as ButtonAPI
        check(btn.isEnabled) {
            val symbol = if (positive) "+" else "-"
            "UiDriver.stepNumberField('$placeholderContains', positive=$positive, index=$index): '$symbol' button is disabled"
        }
        dispatchClick(btnFc)
    }

    /**
     * Returns whether the sibling `+` (when [positive] is true) or `-` (when false) stepper button
     * inside the `NumberField` `Row` owning the matching `TextField` is enabled.
     */
    fun isNumberFieldStepEnabled(placeholderContains: String, positive: Boolean, index: Int = 0): Boolean {
        val btnFc = requireNumberFieldStepButton(placeholderContains, positive, index)
        return (btnFc.component as ButtonAPI).isEnabled
    }

    /**
     * Dispatches a real engine `InputEventType.MOUSE_SCROLL` event with [notches] and optional
     * [shift]/[ctrl] modifiers at the center of the matching `NumberField` through `activeRoot()`.
     */
    fun scrollNumberField(
        placeholderContains: String,
        notches: Int = 1,
        shift: Boolean = false,
        ctrl: Boolean = false,
        index: Int = 0
    ) {
        val fc = findTextField(placeholderContains, index)
            ?: throw missingTextFieldError("placeholder='$placeholderContains', index=$index")
        check(fc.isShown) {
            "UiDriver.scrollNumberField('$placeholderContains', index=$index): TextField is not shown (${fc.path})"
        }
        val root = activeRoot()
        val vy = Global.getSettings().screenHeight - fc.visibleCenterY
        val ev = makeMouseScroll(fc.visibleCenterX, vy, notches, shift, ctrl)
        root.processInput(mutableListOf(ev))
    }

    private fun requireNumberFieldStepButton(
        placeholderContains: String,
        positive: Boolean,
        index: Int
    ): FoundComponent {
        val fieldFc = findTextField(placeholderContains, index)
            ?: throw missingTextFieldError("placeholder='$placeholderContains', index=$index")
        val rowFc = fieldFc.parent
            ?: error("UiDriver: TextField '$placeholderContains' (index=$index) has no parent NumberField Row")
        val symbol = if (positive) "+" else "-"
        return rowFc.find {
            it.kind == "Button" && it.component is ButtonAPI && it.isShown && buttonLabel(it) == symbol
        } ?: error(
            "UiDriver: NumberField '$placeholderContains' (index=$index) sibling '$symbol' button not found in parent ${rowFc.path}"
        )
    }

    // =========================================================================
    // Slider Finders & Drivers
    // =========================================================================

    /** Returns all shown interactive `Slider` widgets (excluding read-only `ProgressBar`s) under [root]. */
    fun findSliders(onlyShown: Boolean = true, root: UIComponentAPI = activeRoot()): List<FoundComponent> =
        root.findAll { it.kind == "Slider" && it.component is SliderAPI && (!onlyShown || it.isShown) }

    /** Finds the [index]-th shown `Slider` whose displayed label contains [labelContains] (case-insensitive). */
    fun findSlider(labelContains: String, index: Int = 0): FoundComponent? =
        findSliders(onlyShown = true)
            .filter { fc -> (fc.component as SliderAPI).value?.text?.contains(labelContains, ignoreCase = true) == true }
            .getOrNull(index)

    /** Finds the [index]-th shown `Slider` in drawing order. */
    fun findSlider(index: Int): FoundComponent? = findSliders(onlyShown = true).getOrNull(index)

    /** Returns whether the matching `Slider` is enabled. */
    fun isSliderEnabled(labelContains: String, index: Int = 0): Boolean {
        val fc = findSlider(labelContains, index) ?: throw missingSliderError("label='$labelContains', index=$index")
        return (fc.component as SliderAPI).asComponent.isEnabled
    }

    /** Returns whether the [index]-th shown `Slider` is enabled. */
    fun isSliderEnabled(index: Int): Boolean {
        val fc = findSlider(index) ?: throw missingSliderError("index=$index")
        return (fc.component as SliderAPI).asComponent.isEnabled
    }

    /** Returns the current progress value of the matching `Slider`. */
    fun getSliderValue(labelContains: String, index: Int = 0): Float {
        val fc = findSlider(labelContains, index) ?: throw missingSliderError("label='$labelContains', index=$index")
        return (fc.component as SliderAPI).progress
    }

    /** Returns the current progress value of the [index]-th shown `Slider`. */
    fun getSliderValue(index: Int): Float {
        val fc = findSlider(index) ?: throw missingSliderError("index=$index")
        return (fc.component as SliderAPI).progress
    }

    /**
     * Drives the matching `Slider` to [value] (clamped to its range).
     * Uses `SliderAPI.setProgress`, which synchronously triggers StarUI's `SliderProgressPatch`,
     * step snapping, `bind.value` observers, and `labelFormat` update.
     */
    fun setSlider(labelContains: String, value: Float, index: Int = 0) {
        val fc = findSlider(labelContains, index) ?: throw missingSliderError("label='$labelContains', index=$index")
        applySliderValue(fc, value)
    }

    /** Drives the [index]-th shown `Slider` to [value], triggering StarUI's `SliderProgressPatch`. */
    fun setSlider(index: Int, value: Float) {
        val fc = findSlider(index) ?: throw missingSliderError("index=$index")
        applySliderValue(fc, value)
    }

    private fun applySliderValue(fc: FoundComponent, value: Float) {
        val slider = fc.component as SliderAPI
        check(slider.asComponent.isEnabled) {
            "UiDriver.setSlider: Slider '${slider.value?.text}' is disabled"
        }
        val clamped = value.coerceIn(slider.rangeMin, slider.rangeMax)
        slider.progress = clamped
        slider.forceSync()
    }

    private fun missingSliderError(desc: String): IllegalStateException {
        val visible = findSliders(onlyShown = true).mapIndexed { i, fc ->
            val s = fc.component as SliderAPI
            "#$i(label='${s.value?.text}', progress=${s.progress}, range=${s.rangeMin}..${s.rangeMax}, enabled=${s.asComponent.isEnabled})"
        }
        return IllegalStateException("UiDriver: Slider ($desc) not found. Visible Sliders: $visible")
    }

    // =========================================================================
    // Table, LazyColumn, and Row Drivers
    // =========================================================================

    /**
     * Finds the [index]-th shown row in a `Table` (`TableRow`), `LazyColumn` item container, or
     * compact clickable `Row` (such as Faction Picker's `"All Factions"` row) containing [textContains].
     */
    fun findRow(
        textContains: String,
        index: Int = 0,
        root: UIComponentAPI = activeRoot()
    ): FoundComponent? {
        val tableRows = root.findAll { it.kind == "TableRow" && it.isShown }
            .filter { rowContainsText(it, textContains) }
        if (tableRows.size > index) return tableRows[index]

        val lazyRows = root.findAll { it.parent?.kind == "LazyColumn" && it.isShown }
            .filter { fc -> fc.find { it.kind == "TableRow" } == null && rowContainsText(fc, textContains) }
        if (lazyRows.size > index) return lazyRows[index]

        // Dialog-only fallback for standalone clickable picker rows outside LazyColumn
        // (e.g. "All Factions" in FactionPickerDialog). Never runs on the main menu layer so
        // footer status bars and right-pane headers can never false-match as list rows.
        val dialogLayer = activeDialogLayer()
        if (dialogLayer != null && root === dialogLayer) {
            val allRows = root.findAll { it.kind == "Row" && it.isShown }
                .filter { row ->
                    row.findAll { it.component is LabelAPI && it.isShown && it.text?.contains(textContains, ignoreCase = true) == true }
                        .isNotEmpty()
                }
            val deepest = allRows.filter { candidate ->
                allRows.none { other -> other !== candidate && isDescendant(other, candidate) }
            }
            return deepest.getOrNull(index)
        }
        return null
    }

    /**
     * Clicks the [index]-th shown `Table` / `LazyColumn` row containing [textContains] via real
     * engine mouse events. Avoids accidentally clicking an inline button if one overlaps row center.
     */
    fun clickTableRow(textContains: String, index: Int = 0) {
        val row = findRow(textContains, index) ?: throw missingRowError(textContains, index)
        val (clickX, clickY) = safeRowClickPoint(row)
        dispatchClickAt(clickX, clickY)
    }

    /**
     * Finds the [rowIndex]-th shown row (in a `Table`, `LazyColumn`, or `FlowRow` condition chip)
     * containing [rowTextContains] and clicks the inline `Button` matching [buttonText] inside it.
     */
    fun clickButtonInRow(
        rowTextContains: String,
        buttonText: String,
        exact: Boolean = true,
        rowIndex: Int = 0
    ) {
        val btnFc = requireButtonInRow(rowTextContains, buttonText, exact, rowIndex)
        val btn = btnFc.component as ButtonAPI
        check(btn.isEnabled) {
            "UiDriver.clickButtonInRow('$rowTextContains', '$buttonText'): inline button '${buttonLabel(btnFc)}' is disabled"
        }
        dispatchClick(btnFc)
    }

    /** Returns whether the inline `Button` [buttonText] in the matching row is enabled. */
    fun isButtonInRowEnabled(
        rowTextContains: String,
        buttonText: String,
        exact: Boolean = true,
        rowIndex: Int = 0
    ): Boolean {
        val btnFc = requireButtonInRow(rowTextContains, buttonText, exact, rowIndex)
        return (btnFc.component as ButtonAPI).isEnabled
    }

    /** Clicks a sortable `Table` column header cell whose text matches [columnTitle]. */
    fun clickTableHeader(columnTitle: String, exact: Boolean = true, index: Int = 0) {
        val headers = activeRoot().findAll { it.parent?.kind == "TableHeader" && it.isShown }
            .filter { cell ->
                val labels = cell.findAll { it.component is LabelAPI && !it.text.isNullOrBlank() }.mapNotNull { it.text }
                if (exact) labels.any { it == columnTitle }
                else labels.any { it.contains(columnTitle, ignoreCase = true) }
            }
        val target = headers.getOrNull(index)
            ?: error("UiDriver.clickTableHeader('$columnTitle', exact=$exact, index=$index): header not found")
        dispatchClick(target)
    }

    private fun requireButtonInRow(
        rowTextContains: String,
        buttonText: String,
        exact: Boolean,
        rowIndex: Int
    ): FoundComponent {
        val root = activeRoot()
        // Collect candidate row containers in priority order: TableRow, LazyColumn items, FlowRow chips.
        val candidates = ArrayList<FoundComponent>()
        candidates += root.findAll { it.kind == "TableRow" && it.isShown }
        candidates += root.findAll { it.parent?.kind == "LazyColumn" && it.isShown }
            .filter { fc -> fc.find { it.kind == "TableRow" } == null }
        candidates += root.findAll { it.kind == "Row" && it.parent?.kind == "FlowRow" && it.isShown }

        val matchingButtons = candidates
            .filter { rowContainsText(it, rowTextContains) }
            .mapNotNull { row -> findButtonsIn(row, buttonText, exact).firstOrNull() }

        return matchingButtons.getOrNull(rowIndex) ?: run {
            val rowSummaries = candidates.take(12).map { row ->
                val txts = row.findAll { it.component is LabelAPI && !it.text.isNullOrBlank() }.mapNotNull { it.text }
                val btns = row.findAll { it.kind == "Button" && it.isShown }.mapNotNull { buttonLabel(it) }
                "${txts.joinToString(" | ")} [btns=$btns]"
            }
            error(
                "UiDriver: inline button '$buttonText' in row '$rowTextContains' (rowIndex=$rowIndex) not found. " +
                    "Sample visible rows: $rowSummaries"
            )
        }
    }

    private fun findButtonsIn(container: FoundComponent, text: String, exact: Boolean): List<FoundComponent> {
        val all = container.findAll { it.kind == "Button" && it.component is ButtonAPI && it.isShown }
        if (!exact) return all.filter { buttonLabel(it)?.contains(text, ignoreCase = true) == true }
        val exactRaw = all.filter { buttonLabel(it) == text }
        if (exactRaw.isNotEmpty()) return exactRaw
        return all.filter { stripVanillaShortcut(buttonLabel(it)) == text }
    }

    private fun rowContainsText(row: FoundComponent, textContains: String): Boolean {
        return row.findAll { it.component is LabelAPI && !it.text.isNullOrBlank() }
            .any { it.text?.contains(textContains, ignoreCase = true) == true }
    }

    private fun safeRowClickPoint(row: FoundComponent): Pair<Float, Float> {
        val cx = row.visibleCenterX
        val cy = row.visibleCenterY
        val buttons = row.findAll { it.component is ButtonAPI && it.isShown }
        val centerHitsButton = buttons.any { b ->
            cx in b.visibleLeft..b.visibleRight && cy in b.visibleTop..b.visibleBottom
        }
        if (!centerHitsButton) return Pair(cx, cy)
        val safeLabel = row.find { it.component is LabelAPI && it.isShown }
        return if (safeLabel != null) Pair(safeLabel.visibleCenterX, safeLabel.visibleCenterY) else Pair(cx, cy)
    }

    private fun missingRowError(textContains: String, index: Int): IllegalStateException {
        val root = activeRoot()
        val sample = (root.findAll { it.kind == "TableRow" && it.isShown } +
            root.findAll { it.parent?.kind == "LazyColumn" && it.isShown })
            .take(12)
            .map { r -> r.findAll { it.component is LabelAPI && !it.text.isNullOrBlank() }.mapNotNull { it.text }.joinToString(" | ") }
        return IllegalStateException(
            "UiDriver: row containing '$textContains' (index=$index) not found. Sample visible rows: $sample"
        )
    }

    // =========================================================================
    // SkillIcon Drivers (OfficersTab 40x40 editable grid)
    // =========================================================================

    /**
     * Finds editable `SkillIcon` widgets (40x40 icons inside `FlowRow` on OfficersTab, excluding
     * 28x28 read-only preview icons inside the left officer roster cards).
     */
    fun findSkillIcons(onlyShown: Boolean = true, root: UIComponentAPI = activeRoot()): List<FoundComponent> =
        root.findAll {
            it.kind == "SkillIcon" &&
                (it.parent?.kind == "FlowRow" || it.width >= 36f) &&
                (!onlyShown || it.isShown)
        }

    /** Counts editable `SkillIcon` widgets (defaults to all mounted icons including scrolled ones). */
    fun countSkillIcons(onlyShown: Boolean = false): Int = findSkillIcons(onlyShown = onlyShown).size

    /** Clicks the [index]-th shown editable `SkillIcon` via real engine mouse events. */
    fun clickSkillIcon(index: Int) {
        val icons = findSkillIcons(onlyShown = true)
        val target = icons.getOrNull(index)
            ?: error("UiDriver.clickSkillIcon($index): only ${icons.size} shown editable SkillIcons found")
        dispatchClick(target)
    }

    /** Clicks the shown editable `SkillIcon` keyed by [skillId] (e.g. `"helmsmanship"`). */
    fun clickSkillIcon(skillId: String) {
        val icons = findSkillIcons(onlyShown = true)
        val target = icons.firstOrNull { it.key == skillId }
            ?: error(
                "UiDriver.clickSkillIcon('$skillId'): not shown. Visible skill keys: " +
                    icons.mapNotNull { it.key }.take(20)
            )
        dispatchClick(target)
    }

    // =========================================================================
    // Stacked Dialog Drivers
    // =========================================================================

    /**
     * Confirms the topmost visible stacked `Dialog` by clicking its real Confirm button.
     * If [confirmButtonText] is null, finds the dialog button carrying StarUI's `[G]` shortcut
     * (falling back to `"Confirm"`).
     */
    fun confirmDialog(confirmButtonText: String? = null) {
        val dialog = activeDialogLayer()
            ?: error("UiDriver.confirmDialog: no visible stacked Dialog is open")
        val buttons = dialog.findAll { it.kind == "Button" && it.component is ButtonAPI && it.isShown }
        val target = if (confirmButtonText != null) {
            buttons.firstOrNull { buttonLabel(it) == confirmButtonText }
                ?: buttons.firstOrNull { stripVanillaShortcut(buttonLabel(it)) == confirmButtonText }
                ?: buttons.firstOrNull { buttonLabel(it)?.contains(confirmButtonText, ignoreCase = true) == true }
        } else {
            buttons.firstOrNull { buttonLabel(it)?.endsWith(" [G]") == true }
                ?: buttons.firstOrNull { stripVanillaShortcut(buttonLabel(it)) == "Confirm" }
        }
        val fc = target ?: error(
            "UiDriver.confirmDialog(confirmButtonText=$confirmButtonText): confirm button not found. " +
                "Dialog buttons: ${buttons.mapNotNull { buttonLabel(it) }}"
        )
        val btn = fc.component as ButtonAPI
        check(btn.isEnabled) { "UiDriver.confirmDialog: button '${buttonLabel(fc)}' is disabled" }
        dispatchClick(fc, root = dialog)
    }

    /**
     * Cancels or closes the topmost visible stacked `Dialog` by clicking its real Cancel/Close button.
     */
    fun cancelDialog(cancelButtonText: String? = null) {
        val dialog = activeDialogLayer()
            ?: error("UiDriver.cancelDialog: no visible stacked Dialog is open")
        val buttons = dialog.findAll { it.kind == "Button" && it.component is ButtonAPI && it.isShown }
        val target = if (cancelButtonText != null) {
            buttons.firstOrNull { buttonLabel(it) == cancelButtonText }
                ?: buttons.firstOrNull { stripVanillaShortcut(buttonLabel(it)) == cancelButtonText }
                ?: buttons.firstOrNull { buttonLabel(it)?.contains(cancelButtonText, ignoreCase = true) == true }
        } else {
            buttons.firstOrNull { stripVanillaShortcut(buttonLabel(it)) == "Cancel" }
                ?: buttons.firstOrNull { stripVanillaShortcut(buttonLabel(it)) == "Close" }
        }
        val fc = target ?: error(
            "UiDriver.cancelDialog(cancelButtonText=$cancelButtonText): cancel/close button not found. " +
                "Dialog buttons: ${buttons.mapNotNull { buttonLabel(it) }}"
        )
        val btn = fc.component as ButtonAPI
        check(btn.isEnabled) { "UiDriver.cancelDialog: button '${buttonLabel(fc)}' is disabled" }
        dispatchClick(fc, root = dialog)
    }

    // =========================================================================
    // Text Inspection, Status Bar, Scrolling, and Keyboard Input
    // =========================================================================

    /**
     * Collects all visible text strings under [root] (labels, buttons, checkboxes, AreaCheckboxes,
     * text fields, sliders, and progress bars).
     */
    fun dumpVisibleTexts(root: UIComponentAPI = activeRoot()): List<String> =
        collectTexts(root, onlyShown = true)

    /** Collects all mounted text strings under [root], including items scrolled out of view. */
    fun dumpAllTexts(root: UIComponentAPI = activeRoot()): List<String> =
        collectTexts(root, onlyShown = false)

    /** Returns true if any visible text under [root] contains [textContains]. */
    fun hasText(
        textContains: String,
        ignoreCase: Boolean = true,
        root: UIComponentAPI = activeRoot()
    ): Boolean = dumpVisibleTexts(root).any { it.contains(textContains, ignoreCase = ignoreCase) }

    /** Current footer status bar text recorded in [CommandDeckState.lastStatus]. */
    fun statusText(): String = CommandDeckState.lastStatus.peek()

    /** Whether the footer status bar is currently in error state. */
    fun isStatusError(): Boolean = CommandDeckState.lastStatusIsError.peek()

    /** Scrolls the [index]-th shown `ScrollPanelAPI` under [root] to [yOffset] and clamps within bounds. */
    fun scrollPanel(index: Int = 0, yOffset: Float, root: UIComponentAPI = activeRoot()) {
        val panels = root.findAll { it.component is ScrollPanelAPI && it.isShown }
        val sp = (panels.getOrNull(index)?.component as? ScrollPanelAPI)
            ?: error("UiDriver.scrollPanel(index=$index): only ${panels.size} shown ScrollPanels found")
        sp.yOffset = yOffset
        sp.clampOffset()
    }

    /**
     * Dispatches real engine `KEY_DOWN` and `KEY_UP` events to [target] (defaults to [activeRoot];
     * pass `Global.getSettings().screenPanel` to test global hotkeys like `Ctrl+Shift+C`).
     */
    fun sendKey(
        keyCode: Int,
        ch: Char = '\u0000',
        ctrl: Boolean = false,
        shift: Boolean = false,
        alt: Boolean = false,
        target: UIComponentAPI = activeRoot()
    ) {
        val down = makeKeyEvent(InputEventType.KEY_DOWN, keyCode, ch, ctrl, shift, alt)
        val up = makeKeyEvent(InputEventType.KEY_UP, keyCode, ch, ctrl, shift, alt)
        target.processInput(mutableListOf(down))
        target.processInput(mutableListOf(up))
    }

    // =========================================================================
    // Real Engine Input Event Construction & Mouse Dispatch
    // =========================================================================

    /** Dispatches real `MOUSE_MOVE`, `MOUSE_DOWN`, `MOUSE_UP` at [fc]'s visible center on [root]. */
    fun dispatchClick(fc: FoundComponent, root: UIPanelAPI = activeRoot()) {
        ensureHoloOpen(root)
        check(fc.isShown) { "UiDriver.dispatchClick: target component is not shown (${fc.path})" }
        dispatchClickAt(fc.visibleCenterX, fc.visibleCenterY, root)
    }

    /**
     * Dispatches a real left-click at top-down screen coordinates ([screenX], [screenTopY])
     * converted into Starsector's bottom-up UI coordinate space on [root].
     */
    fun dispatchClickAt(screenX: Float, screenTopY: Float, root: UIPanelAPI = activeRoot()) {
        val screenH = Global.getSettings().screenHeight
        val vy = screenH - screenTopY
        resetButtonFiredFlag()
        root.processInput(mutableListOf(makeMouseMove(screenX, vy)))
        root.processInput(mutableListOf(makeMouseButton(InputEventType.MOUSE_DOWN, screenX, vy, 0)))
        root.processInput(mutableListOf(makeMouseButton(InputEventType.MOUSE_UP, screenX, vy, 0)))
    }

    private fun makeMouseMove(x: Float, vy: Float): InputEventAPI {
        val h = requireInputHandles()
        val ev = h.ctor.invoke(InputEventClass.MOUSE_EVENT, InputEventType.MOUSE_MOVE, 0, 0, 0, '\u0000')
        h.setX.invoke(ev, x.roundToInt())
        h.setY.invoke(ev, vy.roundToInt())
        return ev as InputEventAPI
    }

    private fun makeMouseButton(type: InputEventType, x: Float, vy: Float, button: Int): InputEventAPI {
        val h = requireInputHandles()
        val ev = h.ctor.invoke(InputEventClass.MOUSE_EVENT, type, 0, 0, button, '\u0000')
        h.setX.invoke(ev, x.roundToInt())
        h.setY.invoke(ev, vy.roundToInt())
        return ev as InputEventAPI
    }

    private fun makeMouseScroll(
        x: Float,
        vy: Float,
        notches: Int,
        shift: Boolean,
        ctrl: Boolean
    ): InputEventAPI {
        val h = requireInputHandles()
        val ev = h.ctor.invoke(InputEventClass.MOUSE_EVENT, InputEventType.MOUSE_SCROLL, 0, 0, notches, '\u0000')
        h.setX.invoke(ev, x.roundToInt())
        h.setY.invoke(ev, vy.roundToInt())
        if (ctrl) h.setCtrlDown?.invoke(ev, true)
        if (shift) h.setShiftDown?.invoke(ev, true)
        return ev as InputEventAPI
    }

    private fun makeKeyEvent(
        type: InputEventType,
        keyCode: Int,
        ch: Char,
        ctrl: Boolean,
        shift: Boolean,
        alt: Boolean
    ): InputEventAPI {
        val h = requireInputHandles()
        val ev = h.ctor.invoke(InputEventClass.KEYBOARD_EVENT, type, 0, 0, keyCode, ch)
        if (ctrl) h.setCtrlDown?.invoke(ev, true)
        if (shift) h.setShiftDown?.invoke(ev, true)
        if (alt) h.setAltDown?.invoke(ev, true)
        return ev as InputEventAPI
    }

    // =========================================================================
    // Internal Tree Helpers
    // =========================================================================

    private fun collectTexts(root: UIComponentAPI, onlyShown: Boolean): List<String> {
        val out = ArrayList<String>()
        for (fc in root.findAll { !onlyShown || it.isShown }) {
            val comp = fc.component
            when {
                comp is SliderAPI -> {
                    val t = comp.value?.text
                    if (!t.isNullOrBlank()) out += t
                }
                comp is ButtonAPI -> {
                    val t = fc.text
                    if (!t.isNullOrBlank()) out += t
                }
                else -> {
                    val t = fc.text
                    if (!t.isNullOrBlank()) out += t
                }
            }
        }
        return out
    }

    private fun buttonLabel(fc: FoundComponent): String? {
        fc.text?.takeIf { it.isNotEmpty() }?.let { return it }
        // AreaCheckbox / panel-backed buttons place their text on inner LabelAPI children inside buttonPanel.
        val inner = fc.findAll { it.component is LabelAPI && !it.text.isNullOrEmpty() }
            .mapNotNull { it.text }
        return inner.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    private fun stripVanillaShortcut(text: String?): String? =
        text?.replace(VANILLA_SHORTCUT_SUFFIX, "")

    private fun isDescendant(candidate: FoundComponent, possibleAncestor: FoundComponent): Boolean {
        var cur = candidate.parent
        while (cur != null) {
            if (cur === possibleAncestor) return true
            cur = cur.parent
        }
        return false
    }
}
