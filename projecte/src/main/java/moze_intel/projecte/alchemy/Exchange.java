package moze_intel.projecte.alchemy;

/** Equal-exchange math, kept free of Minecraft classes so it can be unit tested. */
final class Exchange {
    /** How many target items can be made and how many units of each input are used up.
     *  unitValues[i] is the value of one item of input i, counts[i] how many there are. With the stone every input counts double. At most max items are made (the output's stack size). */
    record Plan(int made, int[] used) {}

    static Plan plan(long[] unitValues, int[] counts, long targetValue, boolean doubled, int max) {
        long total = 0;
        for (int i = 0; i < counts.length; i++) total += unitValues[i] * counts[i] * (doubled ? 2 : 1);
        int made = (int) Math.min(max, total / targetValue);
        int[] used = new int[counts.length];
        long need = made * targetValue;
        for (int i = 0; i < counts.length && need > 0; i++) {
            long unit = unitValues[i] * (doubled ? 2 : 1);
            int take = (int) Math.min(counts[i], (need + unit - 1) / unit);
            used[i] = take;
            need -= take * unit;
        }
        return new Plan(made, used);
    }

}
