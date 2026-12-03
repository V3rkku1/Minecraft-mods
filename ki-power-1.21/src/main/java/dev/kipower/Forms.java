package dev.kipower;

/** Transformations, weakest first; index 0 is base. Server reads the stats, the client the looks. Stored in the state flags. */
public final class Forms {
    /**
     * strength/speed/resistance: effect amplifier, -1 = none. auraH/auraW scale the flame aura. hairStyle: 0 none, 1 spiky,
     * 2 spikier, 3 long down the back, 4 short and slim. bolts: lightning crackling around the body.
     */
    public record Form(String name, int need, float drain, float mult, int strength, int speed, int resistance,
                       int aura, int tip, int bar, float auraH, float auraW, int hair, int hairTip, int hairStyle, int bolts, int boltColor) {}

    public static final Form[] ALL = {
            new Form("Base", 0, 0, 1, -1, -1, -1, 0x60A8FF, 0xC0E8FF, 0x2060FF, 1, 1, 0, 0, 0, 0, 0),
            new Form("Kaioken", 120, 0.15f, 1.2f, 0, 0, -1, 0xFF2018, 0xFF9080, 0xB00000, 1.1f, 1.1f, 0, 0, 0, 0, 0),
            new Form("Super Saiyan", 150, 0.25f, 1.3f, 0, 0, -1, 0xFFC020, 0xFFF4A0, 0xFF9A10, 1, 1, 0xFFC826, 0xFFF78C, 1, 2, 0xFFFFE0),
            new Form("Super Saiyan 2", 190, 0.32f, 1.42f, 1, 0, -1, 0xFFD030, 0xFFFFC8, 0xFFB020, 1.1f, 1, 0xFFD030, 0xFFFFA0, 2, 4, 0xA8E0FF),
            new Form("Super Saiyan 3", 230, 0.5f, 1.55f, 1, 1, -1, 0xFFB810, 0xFFF080, 0xFF9000, 1.35f, 1.15f, 0xFFC020, 0xFFF088, 3, 6, 0xC8ECFF),
            new Form("Super Saiyan God", 260, 0.3f, 1.6f, 1, 1, 0, 0xFF3828, 0xFFB070, 0xD01818, 1.3f, 0.7f, 0xD8202C, 0xFF7070, 4, 0, 0),
            new Form("Super Saiyan Blue", 280, 0.4f, 1.7f, 1, 1, 0, 0x2890FF, 0xB0F4FF, 0x1080FF, 1.05f, 1, 0x1A8CFF, 0x99F2FF, 1, 1, 0xC0F0FF),
            new Form("Ultra Instinct", 320, 0.6f, 1.8f, 1, 2, 0, 0xB8C8FF, 0xF0F4FF, 0x8899CC, 0.9f, 0.9f, 0xC0C8DC, 0xFFFFFF, 4, 0, 0),
            new Form("Ultra Ego", 360, 0.5f, 2.0f, 2, 1, 1, 0x8C28FF, 0xE0A8FF, 0x5010B0, 1.25f, 1.2f, 0x7A1ED8, 0xD090FF, 1, 2, 0xD8A0FF)};

    public static final int KAIOKEN = 1, UI = 7, EGO = 8;
    public static final int SHIFT = 13, MASK = 15 << SHIFT; // bits above the other state flags

    public static int of(int flags) { return (flags & MASK) >> SHIFT; }

    public static Form get(int flags) { return ALL[of(flags)]; }
}
