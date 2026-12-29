import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates the generated 3D flagship phone item models, referenced textures, app icons, and lang bundles.
 */
public final class ModelAndAssetsTest {

    private static int checks = 0;
    private static final List<String> failures = new ArrayList<>();
    private static final Set<Double> VALID_ANGLES = Set.of(-45.0, -22.5, 0.0, 22.5, 45.0);

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) failures.add(what);
    }

    private static Path resolveSharedResources() {
        Path p1 = Path.of("../../shared/src/main/resources");
        if (Files.isDirectory(p1)) return p1.toAbsolutePath().normalize();
        Path p2 = Path.of("shared/src/main/resources");
        if (Files.isDirectory(p2)) return p2.toAbsolutePath().normalize();
        throw new IllegalStateException("Cannot locate shared/src/main/resources from " + Path.of("").toAbsolutePath());
    }

    private static void validateModel(Path assetsRoot, String modelRel) throws Exception {
        Path modelPath = assetsRoot.resolve(modelRel);
        check(Files.isRegularFile(modelPath), "model exists: " + modelRel);
        JsonObject root = JsonParser.parseString(Files.readString(modelPath, StandardCharsets.UTF_8)).getAsJsonObject();

        JsonObject textures = root.getAsJsonObject("textures");
        check(textures != null && !textures.entrySet().isEmpty(), modelRel + " defines textures");
        if (textures != null) {
            for (Map.Entry<String, JsonElement> e : textures.entrySet()) {
                String val = e.getValue().getAsString();
                if (val.startsWith("mcphone:")) {
                    String texRel = "textures/" + val.substring("mcphone:".length()) + ".png";
                    Path texFile = assetsRoot.resolve(texRel);
                    check(Files.isRegularFile(texFile), modelRel + " texture exists: " + texRel);
                }
            }
        }

        JsonArray elements = root.getAsJsonArray("elements");
        check(elements != null && elements.size() >= 90, modelRel + " has >= 90 detailed elements (found " + (elements == null ? 0 : elements.size()) + ")");
        if (elements != null) {
            for (int i = 0; i < elements.size(); i++) {
                JsonObject el = elements.get(i).getAsJsonObject();
                JsonArray from = el.getAsJsonArray("from");
                JsonArray to = el.getAsJsonArray("to");
                check(from != null && from.size() == 3 && to != null && to.size() == 3, modelRel + " element #" + i + " bounds valid");
                if (from != null && to != null) {
                    for (int axis = 0; axis < 3; axis++) {
                        double f = from.get(axis).getAsDouble();
                        double t = to.get(axis).getAsDouble();
                        check(f >= -16.0 && f <= 32.0 && t >= -16.0 && t <= 32.0,
                                modelRel + " element #" + i + " axis " + axis + " within [-16, 32]");
                    }
                }
                if (el.has("rotation")) {
                    JsonObject rot = el.getAsJsonObject("rotation");
                    double angle = rot.get("angle").getAsDouble();
                    check(VALID_ANGLES.contains(angle), modelRel + " element #" + i + " valid rotation angle " + angle);
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path resRoot = resolveSharedResources();
        Path assets = resRoot.resolve("assets/mcphone");

        validateModel(assets, "models/item/phone_black.json");
        validateModel(assets, "models/item/phone_white.json");

        for (String icon : List.of("textures/app/public_chat.png", "textures/app/cloud_warehouse.png", "textures/app/camcorder.png")) {
            check(Files.isRegularFile(assets.resolve(icon)), "app icon exists: " + icon);
        }

        List<String> requiredLangKeys = List.of(
                "key.mcphone.quick_photo",
                "key.mcphone.video_record_toggle",
                "key.mcphone.video_record_pause",
                "key.mcphone.video_save_replay",
                "key.mcphone.camera_night_vision",
                "key.mcphone.camera_preset_cycle",
                "mcphone.app.public_chat",
                "mcphone.app.cloud_warehouse",
                "mcphone.app.camcorder",
                "mcphone.settings.camera_recorder",
                "mcphone.camera.preset.outlast_dv",
                "mcphone.gallery.tab.videos"
        );
        for (String lang : List.of("lang/zh_cn.json", "lang/en_us.json")) {
            Path langPath = assets.resolve(lang);
            check(Files.isRegularFile(langPath), "lang file exists: " + lang);
            JsonObject obj = JsonParser.parseString(Files.readString(langPath, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String key : requiredLangKeys) {
                check(obj.has(key) && !obj.get(key).getAsString().isBlank(), lang + " has non-empty key " + key);
            }
        }

        if (!failures.isEmpty()) {
            System.err.println("FAIL " + failures.size() + " / " + checks);
            failures.forEach(f -> System.err.println("  - " + f));
            System.exit(1);
        }
        System.out.println("ModelAndAssetsTest PASS (" + checks + " checks)");
    }
}
