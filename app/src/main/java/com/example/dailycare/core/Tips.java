package com.example.dailycare.core;

/** Daily awareness messages about long-term effects of daily habits. */
public final class Tips {
    private Tips() {}

    public static final String[] ALL = {
        "High blood pressure usually has no symptoms. Over years it strains the heart, brain and kidneys, so check it even on good days.",
        "High sugar over many years harms the small blood vessels in the eyes. A yearly eye check can find this before sight changes.",
        "High sugar can reduce feeling in the feet, so small cuts go unnoticed and turn serious. Look at your feet every day.",
        "High pressure and high sugar together are hard on the kidneys. Yearly blood and urine tests can pick up early damage.",
        "Less salt usually means lower blood pressure. Pickles, papad, packaged snacks and sauces often hide a lot of it.",
        "Regular brisk walking helps your body use sugar better and helps lower blood pressure over time.",
        "Build up to about 150 minutes of moderate activity a week. A 10-minute walk after a meal counts.",
        "Muscle strengthening on two days a week helps your muscles take up more sugar.",
        "Tablets work only while you take them. Feeling fine is not a reason to stop. Speak to your doctor first.",
        "Tobacco, smoked or chewed, raises the risk of heart attack and stroke. Quitting helps at any age.",
        "Poor sleep can push up both sugar and blood pressure. Try to get at least 7 hours.",
        "Long-lasting stress can raise sugar and pressure and make good habits harder. Start with a few slow breaths.",
        "Alcohol can raise blood pressure, and with some diabetes tablets it can cause low sugar. Less is better.",
        "Fill half your plate with non-starchy vegetables. It leaves less room for foods that push sugar up.",
        "Whole grains and dals raise sugar more slowly than maida or large helpings of white rice.",
        "Sweet drinks and juices raise sugar quickly. Make water your everyday drink.",
        "If you are overweight, losing even 5% of your weight can improve sugar and blood pressure.",
        "Long sitting works against you. Stand and move for a few minutes every half hour.",
        "Some painkillers, such as ibuprofen, can raise blood pressure and strain kidneys. Ask before using them often.",
        "Cholesterol adds to the risk from pressure and sugar. Ask your doctor when your next lipid test is due.",
        "Gum disease is more common with diabetes and can make sugar harder to control. See a dentist regularly.",
        "An HbA1c test reflects your average sugar over about three months. One bad day is not the whole story.",
        "Salt substitutes often contain potassium, which is unsafe with some kidney conditions and medicines. Ask your doctor first.",
        "Sudden face drooping, arm weakness or trouble speaking can mean stroke. Call 112 at once."
    };

    public static String forDay(long epochDay) {
        return ALL[(int) Math.floorMod(epochDay, (long) ALL.length)];
    }
}
