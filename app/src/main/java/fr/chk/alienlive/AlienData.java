package fr.chk.alienlive;

import android.content.Context;
import android.content.SharedPreferences;

public final class AlienData {
    public static final String[] NAMES = {"Pluthorien Alpha", "Pluthorien Sage", "Pluthorien Gardien", "Pluthorien Ombre", "Annunaki ancien", "Personnage personnalisé"};
    public static final int[] PORTRAITS = {R.drawable.alien_alpha, R.drawable.alien_sage, R.drawable.alien_guard, R.drawable.alien_shadow, R.drawable.alien_annunaki, R.drawable.alien_alpha};
    /** Modèles GLB animables inclus hors ligne pour les cinq personnages prédéfinis. */
    public static final String[] MODEL_FILES = {
        "pluthorien_alpha_hd.glb", "pluthorien_sage_hd.glb",
        "pluthorien_guard_hd.glb", "pluthorien_shadow_hd.glb",
        "pluthorien_annunaki_hd.glb"
    };
    public static final String[] SCENES = {
        "Passerelle de Pluthor", "Espace profond", "Monde annunaki", "Décor personnalisé",
        "Grotte des cristaux", "Forêt bioluminescente", "Cité orbitale", "Désert aux deux lunes",
        "Les anneaux d’Iris", "La porte de Vanta", "Les abysses de Nacre",
        "Cockpit du vaisseau", "Surface de Mars", "Surface de la Lune",
        "Cratère de lave", "Falaise de glace", "Tempête sur l’océan",
        "Mégalopole sous la pluie", "Serre orbitale", "Réacteur de fusion",
        "Dunes de Sirocco", "Faille de basalte", "Vallée des geysers",
        "Forêt de spores", "Temple noyé", "Lagune céleste",
        "Anneaux de Saturne", "Nébuleuse d’Orion", "Jupiter depuis Io",
        "Cathédrale de cristal", "Ruines dans les nuages", "Cité des cascades",
        "Montagnes boréales", "Forêt de séquoias", "Archipel tropical",
        "Hangar de lancement", "Laboratoire cryogénique", "Couloir de survie",
        "Gouffre sous-marin", "Foudre pourpre", "Banquise d’Europe"
    };
    public static final int[] BACKGROUNDS = {
        R.drawable.scene_bridge,R.drawable.scene_space,R.drawable.scene_annunaki,R.drawable.scene_bridge,
        R.drawable.scene_crystal_cavern,R.drawable.scene_bioluminescent_forest,
        R.drawable.scene_orbital_city,R.drawable.scene_two_moons,
        R.drawable.scene_iris_sea,R.drawable.scene_vanta_gate,R.drawable.scene_nacre_abyss,
        R.drawable.scene_live_01, R.drawable.scene_live_02, R.drawable.scene_live_03,
        R.drawable.scene_live_04, R.drawable.scene_live_05, R.drawable.scene_live_06,
        R.drawable.scene_live_07, R.drawable.scene_live_08, R.drawable.scene_live_09,
        R.drawable.scene_live_10, R.drawable.scene_live_11, R.drawable.scene_live_12,
        R.drawable.scene_live_13, R.drawable.scene_live_14, R.drawable.scene_live_15,
        R.drawable.scene_live_16, R.drawable.scene_live_17, R.drawable.scene_live_18,
        R.drawable.scene_live_19, R.drawable.scene_live_20, R.drawable.scene_live_21,
        R.drawable.scene_live_22, R.drawable.scene_live_23, R.drawable.scene_live_24,
        R.drawable.scene_live_25, R.drawable.scene_live_26, R.drawable.scene_live_27,
        R.drawable.scene_live_28, R.drawable.scene_live_29, R.drawable.scene_live_30
    };
    public static final int CUSTOM_CHARACTER=5;
    public static final int CUSTOM_SCENE=3;
    // These IDs are persisted in preferences. Never reorder SCENES for presentation.
    public static final int IRIS=8, VANTA=9, NACRE=10;
    public static final int FIRST_LIVE=11;
    public static boolean hasWorldLayer(int scene) {
        return scene==IRIS || scene==VANTA || scene==NACRE || (scene>=FIRST_LIVE&&scene<SCENES.length);
    }
    public static java.io.File file(Context c,boolean scene){
        return new java.io.File(c.getFilesDir(),scene?"custom-scene.webp":"custom-character.webp");
    }
    private AlienData() { }
    public static SharedPreferences prefs(Context c) { return c.getSharedPreferences("alien_live", Context.MODE_PRIVATE); }
    public static int character(Context c) { return Math.max(0,Math.min(NAMES.length-1,prefs(c).getInt("character",0))); }
    public static int scene(Context c) { return Math.max(0,Math.min(SCENES.length-1,prefs(c).getInt("scene",0))); }
}
