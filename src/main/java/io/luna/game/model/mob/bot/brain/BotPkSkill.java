package io.luna.game.model.mob.bot.brain;

import api.bot.action.PkSkillTuning;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * How well a bot fights other players. It is apart from the personality, saved with the account and never shown to
 * players. Every {@link Area} has a talent of its own, so a bot may switch gear brilliantly and pray badly.
 * <p>
 * All numbers behind a level are in {@link PkSkillTuning}.
 *
 * @author cbartram
 */
public final class BotPkSkill {

    /**
     * What a bot can be good or bad at in a fight against a player.
     */
    public enum Area {
        /**
         * Choosing the overhead prayer.
         */
        PRAYER,

        /**
         * Choosing an attack style and changing into its gear.
         */
        SWITCHING,

        /**
         * Saving special attack energy for a kill, and combining special attacks.
         */
        SPECIALS,

        /**
         * Holding an opponent in place, and using the time.
         */
        FREEZING,

        /**
         * Eating in time and eating two kinds of food at once.
         */
        EATING,

        /**
         * Reading the state of a fight, such as what the opponent can still survive.
         */
        JUDGEMENT
    }

    /**
     * The four names for a range of levels, used for drawing, tuning and counting.
     */
    public enum Kind {
        LACKLUSTER, ORDINARY, GOOD, MASTER
    }

    /**
     * Draws the skill of a new account, or of an old one that has none yet.
     *
     * @param hunter Whether the bot goes out to fight players. Other bots are never more than good at it.
     * @param random The source of the draw.
     */
    public static BotPkSkill draw(boolean hunter, RandomGenerator random) {
        Kind overall = PkSkillTuning.drawKind(hunter, random);
        Map<Area, Double> talents = new EnumMap<>(Area.class);
        for (Area area : Area.values()) {
            talents.put(area, PkSkillTuning.drawTalent(PkSkillTuning.drawAreaKind(overall, hunter, random),
                    hunter, random));
        }
        return new BotPkSkill(PkSkillTuning.drawTalent(overall, hunter, random), talents, 0);
    }

    /**
     * Returns a skill with the same talent in every area.
     */
    public static BotPkSkill uniform(double talent) {
        Map<Area, Double> talents = new EnumMap<>(Area.class);
        for (Area area : Area.values()) {
            talents.put(area, talent);
        }
        return new BotPkSkill(talent, talents, 0);
    }

    /**
     * Restores a saved skill. An area that the save does not know yet gets the overall talent.
     */
    public static BotPkSkill load(JsonObject object) {
        double overall = talent(object.get("overall"), PkSkillTuning.DEFAULT_TALENT);
        Map<Area, Double> talents = new EnumMap<>(Area.class);
        for (Area area : Area.values()) {
            talents.put(area, talent(object.get(area.name()), overall));
        }
        JsonElement fights = object.get("fights");
        return new BotPkSkill(overall, talents, fights == null ? 0 : Math.max(0, fights.getAsInt()));
    }

    private static double talent(JsonElement element, double other) {
        double value = element == null ? other : element.getAsDouble();
        return Double.isFinite(value) ? Math.min(1.0, Math.max(0.0, value)) : other;
    }

    /**
     * The talent the areas were drawn around.
     */
    private final double overall;

    /**
     * What the bot was born with in each area, from 0 to 1.
     */
    private final Map<Area, Double> talents;

    /**
     * How many fights against players the bot finished.
     */
    private int fights;

    private BotPkSkill(double overall, Map<Area, Double> talents, int fights) {
        this.overall = overall;
        this.talents = Objects.requireNonNull(talents);
        this.fights = fights;
    }

    /**
     * Writes the talents and the number of fights.
     */
    public JsonObject save() {
        JsonObject object = new JsonObject();
        object.addProperty("overall", overall);
        talents.forEach((area, talent) -> object.addProperty(area.name(), talent));
        object.addProperty("fights", fights);
        return object;
    }

    /**
     * Returns how good the bot is at {@code area} now, from 0 to 1, with what it learned in its fights.
     */
    public double level(Area area) {
        return PkSkillTuning.grown(talents.get(area), fights);
    }

    /**
     * Returns the kind of fighter the bot is overall, which fights are counted by.
     */
    public Kind kind() {
        return PkSkillTuning.kindOf(overall());
    }

    /**
     * Returns how good the bot is overall now, from 0 to 1.
     */
    public double overall() {
        return PkSkillTuning.grown(overall, fights);
    }

    /**
     * Counts a finished fight against a player, from which the bot learns a little.
     */
    public void learn() {
        if (fights < Integer.MAX_VALUE) {
            fights++;
        }
    }

    /**
     * Returns how many fights against players the bot finished.
     */
    public int fights() {
        return fights;
    }
}
