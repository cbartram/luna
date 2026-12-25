package io.luna;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.annotations.SerializedName;
import io.luna.util.GsonUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Loads {@link LunaSettings} from {@code luna.jsonc}, then lets environment variables override any setting.
 * <p>
 * Each setting's variable is {@code LUNA_} followed by its path in upper case, joined by underscores. For example,
 * {@code LUNA_GAME_PORT} sets {@code game.port} and {@code LUNA_BOTS_BASE_ONLINE_COUNT} sets
 * {@code bots.base_online_count}. The names come from the settings classes, so a setting the file leaves out can be
 * set this way too. Booleans take {@code true} or {@code false}, enums take a constant name in any case, and lists take
 * a comma separated value or a JSON array, and maps take a JSON object. A variable that is empty or blank is ignored, so a list is emptied with
 * {@code []}.
 *
 * @author cbartram
 */
final class LunaSettingsLoader {

    /**
     * The prefix shared by every setting's environment variable.
     */
    static final String PREFIX = "LUNA_";

    /**
     * The loaded settings, with the names of the variables that were applied, and of the variables that look like
     * settings but match none. Neither list holds values, since some settings are passwords.
     */
    record Result(LunaSettings settings, List<String> applied, List<String> unmatched) {
    }

    /**
     * How a variable's text is turned into JSON.
     */
    enum Kind {
        BOOLEAN, NUMBER, ENUM, LIST, MAP, TEXT
    }

    /**
     * A setting that can be overridden: its path from the root of {@code luna.jsonc}, its field type, and for a list,
     * the type of its elements when that is known.
     */
    record Setting(List<String> path, Kind kind, Class<?> type, Class<?> elementType) {
    }

    /**
     * Every setting by variable name, with the names that more than one setting maps to.
     */
    record Settings(Map<String, Setting> byName, Set<String> ambiguous, Set<String> sectionPrefixes) {
    }

    /**
     * Reads the settings file and applies every matching variable in {@code environment}.
     *
     * @param file The settings file.
     * @param environment The environment variables, usually {@link System#getenv()}.
     * @return The settings, and which variables were applied or ignored.
     * @throws IOException If the file cannot be read.
     * @throws IllegalArgumentException If a variable holds a value its setting cannot take.
     */
    static Result load(Path file, Map<String, String> environment) throws IOException {
        JsonObject root;
        try (BufferedReader reader = Files.newBufferedReader(file)) {
            // Lenient, like Gson.fromJson, so the comments in luna.jsonc are skipped.
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                throw new IOException(file + " must hold a JSON object.");
            }
            root = parsed.getAsJsonObject();
        }
        List<String> unmatched = new ArrayList<>();
        List<String> applied = apply(root, environment, unmatched);
        // Reading the merged JSON as text keeps the same Gson checks as reading the file itself.
        LunaSettings settings = GsonUtils.GSON.fromJson(root.toString(), LunaSettings.class);
        return new Result(settings, applied, unmatched);
    }

    /**
     * Writes the values of the matching variables in {@code environment} into {@code root}.
     *
     * @param root The parsed settings file, changed in place.
     * @param environment The environment variables.
     * @param unmatched Receives the names of variables under a settings section that match no setting.
     * @return The names of the variables that were applied, in alphabetical order.
     */
    static List<String> apply(JsonObject root, Map<String, String> environment, List<String> unmatched) {
        Settings settings = settings();
        List<String> applied = new ArrayList<>();
        for (String name : new TreeSet<>(environment.keySet())) {
            if (!name.startsWith(PREFIX)) {
                continue;
            }
            Setting setting = settings.byName().get(name);
            if (setting == null) {
                if (settings.sectionPrefixes().stream().anyMatch(name::startsWith)) {
                    unmatched.add(name);
                }
                continue;
            }
            String value = environment.get(name);
            if (value == null || value.isBlank()) {
                continue;
            }
            if (settings.ambiguous().contains(name)) {
                throw new IllegalArgumentException(name + " matches more than one setting, so it cannot be used.");
            }
            List<String> path = setting.path();
            JsonObject parent = root;
            for (String key : path.subList(0, path.size() - 1)) {
                JsonElement child = parent.get(key);
                if (child == null || child.isJsonNull()) {
                    child = new JsonObject();
                    parent.add(key, child);
                } else if (!child.isJsonObject()) {
                    throw new IllegalArgumentException(name + " cannot be applied, because \"" + key
                            + "\" in luna.jsonc is not an object.");
                }
                parent = child.getAsJsonObject();
            }
            parent.add(path.getLast(), parse(name, setting, value));
            applied.add(name);
        }
        return applied;
    }

    /**
     * Builds the variable name for a path of settings keys.
     */
    static String variableName(List<String> path) {
        return PREFIX + path.stream()
                .map(key -> key.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "_"))
                .collect(Collectors.joining("_"));
    }

    /**
     * Finds every setting by walking the fields of {@link LunaSettings} the way Gson does.
     */
    static Settings settings() {
        Map<String, Setting> byName = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        collect(LunaSettings.class, List.of(), new HashSet<>(), byName, ambiguous);
        Set<String> sectionPrefixes = byName.values().stream()
                .filter(setting -> setting.path().size() > 1)
                .map(setting -> variableName(setting.path().subList(0, 1)) + "_")
                .collect(Collectors.toSet());
        return new Settings(byName, ambiguous, sectionPrefixes);
    }

    private static void collect(Class<?> type, List<String> path, Set<Class<?>> enclosing,
                                Map<String, Setting> byName, Set<String> ambiguous) {
        if (!enclosing.add(type)) {
            return;
        }
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers) || field.isSynthetic()) {
                    continue;
                }
                List<String> fieldPath = new ArrayList<>(path);
                fieldPath.add(jsonName(field));
                Class<?> fieldType = field.getType();
                if (isGroup(fieldType)) {
                    collect(fieldType, fieldPath, enclosing, byName, ambiguous);
                } else {
                    String name = variableName(fieldPath);
                    Setting setting = new Setting(List.copyOf(fieldPath), kind(fieldType), fieldType,
                            elementType(field));
                    if (byName.putIfAbsent(name, setting) != null) {
                        ambiguous.add(name);
                    }
                }
            }
        }
        enclosing.remove(type);
    }

    private static String jsonName(Field field) {
        SerializedName serializedName = field.getAnnotation(SerializedName.class);
        return serializedName != null ? serializedName.value()
                : GsonUtils.GSON.fieldNamingStrategy().translateName(field);
    }

    /**
     * Whether a field holds a group of settings, such as {@code game.websocket}, rather than a single value.
     */
    private static boolean isGroup(Class<?> type) {
        String name = type.getName();
        return !type.isPrimitive() && !type.isEnum() && !type.isArray() && !Collection.class.isAssignableFrom(type)
                && !Map.class.isAssignableFrom(type) && !name.startsWith("java.") && !name.startsWith("kotlin.");
    }

    /**
     * The element type of an array or collection field, or {@code null} when it is not a plain class.
     */
    private static Class<?> elementType(Field field) {
        if (field.getType().isArray()) {
            return field.getType().getComponentType();
        }
        if (field.getGenericType() instanceof ParameterizedType parameterized
                && parameterized.getActualTypeArguments().length == 1
                && parameterized.getActualTypeArguments()[0] instanceof Class<?> element) {
            return element;
        }
        return null;
    }

    private static Kind kind(Class<?> type) {
        if (type == boolean.class || type == Boolean.class) {
            return Kind.BOOLEAN;
        }
        if (type == char.class || type == Character.class) {
            return Kind.TEXT;
        }
        if (type.isPrimitive() || Number.class.isAssignableFrom(type)) {
            return Kind.NUMBER;
        }
        if (type.isEnum()) {
            return Kind.ENUM;
        }
        if (type.isArray() || Collection.class.isAssignableFrom(type)) {
            return Kind.LIST;
        }
        if (Map.class.isAssignableFrom(type)) {
            return Kind.MAP;
        }
        return Kind.TEXT;
    }

    private static JsonElement parse(String name, Setting setting, String value) {
        String trimmed = value.strip();
        return switch (setting.kind()) {
            case BOOLEAN -> {
                if (!trimmed.equalsIgnoreCase("true") && !trimmed.equalsIgnoreCase("false")) {
                    throw invalid(name, value, "true or false");
                }
                yield new JsonPrimitive(Boolean.parseBoolean(trimmed));
            }
            case NUMBER -> new JsonPrimitive(number(name, value, setting.type()));
            case ENUM -> new JsonPrimitive(constantName(name, value, trimmed, setting.type(), "one of "));
            case LIST -> {
                JsonArray items;
                if (trimmed.startsWith("[")) {
                    JsonElement parsed;
                    try {
                        parsed = JsonParser.parseString(trimmed);
                    } catch (RuntimeException e) {
                        throw invalid(name, value, "a JSON array or a comma separated list");
                    }
                    if (!parsed.isJsonArray()) {
                        throw invalid(name, value, "a JSON array or a comma separated list");
                    }
                    items = parsed.getAsJsonArray();
                } else {
                    items = new JsonArray();
                    for (String item : trimmed.split(",")) {
                        if (!item.isBlank()) {
                            items.add(item.strip());
                        }
                    }
                }
                Class<?> elementType = setting.elementType();
                if (elementType != null && elementType.isEnum()) {
                    JsonArray constants = new JsonArray();
                    for (JsonElement item : items) {
                        if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                            throw invalid(name, value, "a list of " + String.join(", ", constants(elementType)));
                        }
                        constants.add(constantName(name, value, item.getAsString().strip(), elementType, "a list of "));
                    }
                    items = constants;
                }
                yield items;
            }
            case MAP -> {
                JsonElement parsed;
                try {
                    parsed = JsonParser.parseString(trimmed);
                } catch (RuntimeException e) {
                    throw invalid(name, value, "a JSON object");
                }
                if (!parsed.isJsonObject()) {
                    throw invalid(name, value, "a JSON object");
                }
                yield parsed;
            }
            // Not trimmed, because surrounding spaces may belong to the value, as in a password.
            case TEXT -> new JsonPrimitive(value);
        };
    }

    /**
     * Parses a number, checking that it fits the field, so mistakes are reported with the variable's name.
     */
    private static BigDecimal number(String name, String value, Class<?> type) {
        BigDecimal number;
        try {
            number = new BigDecimal(value.strip());
        } catch (NumberFormatException e) {
            throw invalid(name, value, "a number");
        }
        try {
            if (type == int.class || type == Integer.class) {
                number.intValueExact();
            } else if (type == long.class || type == Long.class) {
                number.longValueExact();
            } else if (type == short.class || type == Short.class) {
                number.shortValueExact();
            } else if (type == byte.class || type == Byte.class) {
                number.byteValueExact();
            }
        } catch (ArithmeticException e) {
            throw invalid(name, value, "a whole number that fits in "
                    + type.getSimpleName().toLowerCase(Locale.ROOT));
        }
        return number;
    }

    /**
     * Finds the enum constant named by {@code text}, ignoring case, and returns its exact name.
     */
    private static String constantName(String name, String value, String text, Class<?> enumType, String expected) {
        List<String> constants = constants(enumType);
        return constants.stream().filter(text::equalsIgnoreCase).findFirst()
                .orElseThrow(() -> invalid(name, value, expected + String.join(", ", constants)));
    }

    private static List<String> constants(Class<?> enumType) {
        return Arrays.stream(enumType.getEnumConstants()).map(constant -> ((Enum<?>) constant).name()).toList();
    }

    private static IllegalArgumentException invalid(String name, String value, String expected) {
        return new IllegalArgumentException(name + " must be " + expected + ", but is \"" + value + "\".");
    }

    private LunaSettingsLoader() {
    }
}
