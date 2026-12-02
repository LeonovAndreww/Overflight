package dev.overflight.fabric175;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;

import dev.overflight.core.config.OverflightConfig;

/**
 * Settings screen, opened by {@code /overflight config}: a preset button, yes/no buttons and number fields. The
 * overridden methods keep their intermediary names (Legacy Fabric's yarn for 1.7.5 leaves Screen unnamed); each is
 * marked with what it is.
 */
public class ConfigScreen extends Screen {

    private static final String[] PRESETS = {"realistic", "fancy", "chemtrail", "custom"};
    private static final int ID_DONE = 100;
    private static final int ID_CANCEL = 101;
    private static final int ID_PRESET = 102;
    private static final int ROW = 24;

    private final Screen parent;
    private final List<String> keys = new ArrayList<String>();
    private final List<TextFieldWidget> fields = new ArrayList<TextFieldWidget>();
    private final List<String> original = new ArrayList<String>();
    private final List<Boolean> flags = new ArrayList<Boolean>();
    private String preset;
    private String originalPreset;
    private String message = "";

    public ConfigScreen(Screen parent) {
        this.parent = parent;
    }

    @Override
    public void method_21947() { // init
        field_22537.clear();
        fields.clear();
        keys.clear();
        original.clear();
        flags.clear();
        OverflightConfig c = SkyRenderer.get().config();
        if (preset == null) {
            preset = c.preset;
            originalPreset = c.preset;
        }
        int left = field_22535 / 2 - 155;
        int top = 40;
        field_22537.add(new ButtonWidget(ID_PRESET, left, top - 4, 150, 20, "Look preset: " + preset));
        int i = 0;
        for (Map.Entry<String, Class<?>> e : ConfigOptions.TYPES.entrySet()) {
            String key = e.getKey();
            Object value = ConfigOptions.read(c, key);
            int col = i % 2;
            int row = i / 2 + 1;
            int x = left + col * 160;
            int y = top + row * ROW;
            keys.add(key);
            original.add(String.valueOf(value));
            if (e.getValue() == Boolean.class) {
                flags.add((Boolean) value);
                fields.add(null);
                field_22537.add(new ButtonWidget(i, x, y - 4, 150, 20, label(key, (Boolean) value)));
            } else {
                flags.add(null);
                TextFieldWidget field = new TextFieldWidget(field_22540, x + 100, y - 4, 50, 20);
                field.setMaxLength(8);
                field.setText(String.valueOf(value));
                fields.add(field);
            }
            i++;
        }
        int bottom = top + ((i + 1) / 2 + 2) * ROW;
        field_22537.add(new ButtonWidget(ID_DONE, field_22535 / 2 - 155, bottom, 150, 20, "Done"));
        field_22537.add(new ButtonWidget(ID_CANCEL, field_22535 / 2 + 5, bottom, 150, 20, "Cancel"));
    }

    /** For the CI run: types a value into the field of one option, presses Done, reports the stored value. */
    String selfTest(String key, String text) {
        int at = keys.indexOf(key);
        fields.get(at).setText(text);
        method_21930(new ButtonWidget(ID_DONE, 0, 0, 1, 1, "Done"));
        return key + "=" + ConfigOptions.read(SkyRenderer.get().config(), key) + " message=" + message;
    }

    private static String label(String key, boolean on) {
        return key + ": " + (on ? "yes" : "no");
    }

    @Override
    protected void method_21930(ButtonWidget button) { // button pressed
        if (button.id == ID_CANCEL) {
            field_22534.setScreen(parent);
        } else if (button.id == ID_DONE) {
            if (apply()) {
                field_22534.setScreen(parent);
            }
        } else if (button.id == ID_PRESET) {
            int at = java.util.Arrays.asList(PRESETS).indexOf(preset);
            preset = PRESETS[(at + 1) % PRESETS.length];
            button.field_22510 = "Look preset: " + preset;
        } else if (button.id >= 0 && button.id < keys.size() && flags.get(button.id) != null) {
            boolean now = !flags.get(button.id);
            flags.set(button.id, now);
            button.field_22510 = label(keys.get(button.id), now);
        }
    }

    /** Applies the preset first, then every option the player changed, so a preset never wipes a hand-set value. */
    private boolean apply() {
        OverflightConfig c = SkyRenderer.get().config();
        List<Object> values = new ArrayList<Object>();
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            Class<?> type = ConfigOptions.TYPES.get(key);
            Object value;
            if (type == Boolean.class) {
                value = flags.get(i);
            } else {
                String text = fields.get(i).getText().trim().replace(',', '.');
                try {
                    value = type == Integer.class ? (Object) Integer.valueOf(text) : (Object) Double.valueOf(text);
                } catch (NumberFormatException ex) {
                    message = key + ": \"" + text + "\" is not a number";
                    return false;
                }
                if (value instanceof Double && (((Double) value).isNaN() || ((Double) value).isInfinite())) {
                    message = key + ": not a finite number";
                    return false;
                }
            }
            values.add(value);
        }
        if (!preset.equals(originalPreset)) {
            c.preset = preset;
            c.applyPreset();
        }
        for (int i = 0; i < keys.size(); i++) {
            if (!String.valueOf(values.get(i)).equals(original.get(i))) {
                ConfigOptions.write(c, keys.get(i), values.get(i));
            }
        }
        c.sanitise();
        SkyRenderer.get().applyConfig(c);
        ConfigIo.save(c);
        return true;
    }

    @Override
    protected void method_21924(char typed, int code) { // key typed
        for (TextFieldWidget field : fields) {
            if (field != null && field.isFocused() && field.keyPressed(typed, code)) {
                return;
            }
        }
        if (code == 1) {
            field_22534.setScreen(parent);
        }
    }

    @Override
    protected void method_21926(int x, int y, int button) { // mouse clicked
        super.method_21926(x, y, button);
        for (TextFieldWidget field : fields) {
            if (field != null) {
                field.mouseClicked(x, y, button);
            }
        }
    }

    @Override
    public void method_21936() { // tick
        for (TextFieldWidget field : fields) {
            if (field != null) {
                field.tick();
            }
        }
    }

    @Override
    public void method_21925(int mouseX, int mouseY, float partial) { // render
        method_21946(); // background
        method_21881(field_22540, "Overflight settings", field_22535 / 2, 15, 0xFFFFFF);
        int left = field_22535 / 2 - 155;
        for (int i = 0; i < keys.size(); i++) {
            TextFieldWidget field = fields.get(i);
            if (field != null) {
                int x = left + (i % 2) * 160;
                int y = 40 + (i / 2 + 1) * ROW;
                field_22540.draw(keys.get(i), x, y + 2, 0xE0E0E0);
                field.render();
            }
        }
        if (!message.isEmpty()) {
            method_21881(field_22540, message, field_22535 / 2, field_22536 - 20, 0xFF5555);
        }
        super.method_21925(mouseX, mouseY, partial);
    }
}
