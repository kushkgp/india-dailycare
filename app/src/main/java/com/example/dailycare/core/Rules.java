package com.example.dailycare.core;

/**
 * Alert rules for adults with high BP and diabetes who take tablets (not insulin).
 * The numbers are general defaults. A doctor should confirm the targets.
 */
public final class Rules {
    private Rules() {}

    public enum Level { NORMAL, ABOVE_TARGET, SEE_DOCTOR, URGENT }

    public enum SugarTag {
        FASTING("Fasting"), BEFORE_MEAL("Before a meal"), AFTER_MEAL("2 hours after a meal"), BEDTIME("Bedtime");
        public final String label;
        SugarTag(String label) { this.label = label; }
    }

    public static final class Targets {
        public int sysBelow = 130;
        public int diaBelow = 80;
        public int fastingMin = 80;
        public int fastingMax = 130;
        public int afterMealBelow = 180;
    }

    public static final class Result {
        public final Level level;
        public final String title;
        public final String advice;
        public final boolean lowSugar;
        Result(Level level, String title, String advice, boolean lowSugar) {
            this.level = level;
            this.title = title;
            this.advice = advice;
            this.lowSugar = lowSugar;
        }
    }

    private static final String LOW_SUGAR_STEPS =
            "If awake and able to swallow, take 15 g of fast sugar now: glucose tablets or powder, "
            + "3 teaspoons of sugar in water, or half a cup of fruit juice. "
            + "If you take acarbose or voglibose, use glucose, not table sugar or juice. "
            + "Check again in 15 minutes and repeat until it is 70 or more, then eat a snack or meal.\n\n"
            + "If the person is confused, fainting or cannot swallow, put nothing in the mouth and call 112.";

    public static boolean validBp(int sys, int dia) {
        return sys >= 50 && sys <= 300 && dia >= 30 && dia <= 200 && sys > dia;
    }

    public static boolean validPulse(int pulse) {
        return pulse >= 30 && pulse <= 220;
    }

    public static boolean validSugar(int mgdl) {
        return mgdl >= 20 && mgdl <= 600;
    }

    public static boolean validTargets(Targets t) {
        return t.sysBelow >= 100 && t.sysBelow <= 160
                && t.diaBelow >= 60 && t.diaBelow <= 100
                && t.fastingMin >= 70 && t.fastingMin < t.fastingMax && t.fastingMax <= 200
                && t.afterMealBelow >= 120 && t.afterMealBelow <= 250;
    }

    public static Result bp(int sys, int dia, Targets t) {
        if (sys >= 180 || dia >= 120) {
            return new Result(Level.URGENT, "Very high blood pressure",
                    "Call 112 now if there is chest pain, breathlessness, weakness or numbness, "
                    + "trouble speaking, a change in vision, severe headache or confusion.\n\n"
                    + "If there are none of these, sit quietly for 5 minutes and measure again. "
                    + "If it is still this high, contact your doctor today.", false);
        }
        if (sys < 90 || dia < 60) {
            return new Result(Level.SEE_DOCTOR, "Low blood pressure reading",
                    "Sit or lie down and measure again. If you feel dizzy or weak, or this keeps "
                    + "happening, contact your doctor. If someone faints, call 112.", false);
        }
        if (sys >= t.sysBelow || dia >= t.diaBelow) {
            return new Result(Level.ABOVE_TARGET, "Above your target",
                    "Rest for 5 minutes and measure again. If readings stay above target for a week, "
                    + "show them to your doctor. Do not change your tablets yourself.", false);
        }
        return new Result(Level.NORMAL, "Within your target", "Keep it up.", false);
    }

    public static Result sugar(int mgdl, SugarTag tag, Targets t) {
        if (mgdl < 54) {
            return new Result(Level.URGENT, "Dangerously low sugar",
                    LOW_SUGAR_STEPS + "\n\nTell your doctor today.", true);
        }
        if (mgdl < 70) {
            return new Result(Level.SEE_DOCTOR, "Low sugar",
                    LOW_SUGAR_STEPS + "\n\nTell your doctor, as your tablets may need review.", true);
        }
        if (mgdl >= 300) {
            return new Result(Level.SEE_DOCTOR, "Very high sugar",
                    "Drink water and contact your doctor today.\n\nCall 112 if there is vomiting, "
                    + "heavy drowsiness, confusion or difficulty breathing.", false);
        }
        boolean beforeFood = tag == SugarTag.FASTING || tag == SugarTag.BEFORE_MEAL;
        boolean high = beforeFood ? mgdl > t.fastingMax : mgdl >= t.afterMealBelow;
        if (high) {
            return new Result(Level.ABOVE_TARGET, "Above your target",
                    "Note what you ate and how active you were. If readings stay high, show them to "
                    + "your doctor. Do not take extra tablets.", false);
        }
        if (beforeFood && mgdl < t.fastingMin) {
            return new Result(Level.ABOVE_TARGET, "Slightly below your target",
                    "Do not delay your meal. Keep glucose with you and watch for shaking, sweating "
                    + "or sudden hunger.", false);
        }
        return new Result(Level.NORMAL, "Within your target", "Keep it up.", false);
    }
}
