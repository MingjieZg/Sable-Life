package dev.sablelife.client;

import dev.sablelife.module.VirtualModule;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

enum OrbSection {
    LAUNCH("launch",null), CHARGE("charge","orbCharge"), DEFLECT("deflect","orbDeflect"),
    BLAST("blast","explode"), APPEARANCE("appearance",null), SOUND("sound",null);

    private final String label, toggle;
    OrbSection(String label,String toggle) {
        this.label="dashboard.sablelife.orb_tab_"+label;
        this.toggle=toggle;
    }

    Component title(VirtualModule module) {
        var name=Component.translatable(label);
        if(toggle==null || module.value(toggle)!=1) return name;
        return Component.empty().append(Component.literal("✓ ").withStyle(ChatFormatting.GREEN)).append(name);
    }

    boolean includes(VirtualModule orb,String key) {
        // Charge interruption uses the same thresholds as deflection.
        if(this==CHARGE && orb.value("orbCharge")==1 && orb.value("orbInterrupt")==1
                && switch(key) {
                    case "orbMeasure","orbHits","orbDamage","orbMargin" -> true;
                    default -> false;
                }) return true;
        return of(key)==this;
    }

    static OrbSection of(String key) {
        if(key.contains("Sound")) return SOUND;
        if(key.startsWith("blast") || key.startsWith("impact")) return BLAST;
        if(key.startsWith("orbColor") || key.startsWith("orbReturnColor") || key.startsWith("orbShell")
                || key.startsWith("orbRing") || key.startsWith("orbVortex") || key.startsWith("orbArc")
                || key.startsWith("orbBurst")) return APPEARANCE;
        return switch(key) {
            case "orbPreview","orbCore","orbRender","orbSpin","orbGlow","orbRays" -> APPEARANCE;
            case "orbCharge","chargeTime","orbInitial","orbFollow","orbInterrupt","orbBreakChannel" -> CHARGE;
            case "orbDeflect","orbMeasure","orbHits","orbDamage","orbMargin","orbResponse",
                    "orbMultiplier","orbDeflectChannel","orbReturnChannel" -> DEFLECT;
            case "explode","orbKnockback" -> BLAST;
            default -> LAUNCH;
        };
    }
}
