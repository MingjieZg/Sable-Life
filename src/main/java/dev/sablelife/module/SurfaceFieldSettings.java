package dev.sablelife.module;

import java.util.List;

/** Shared mode visibility, also exercised without a client. Stored hidden values are retained. */
public final class SurfaceFieldSettings {
    public static boolean isDeployableShield(VirtualModule module) {
        return module.type().equals("visual_shockwave") && module.value("shockPattern") == ShieldVisualPacket.MODULE_PATTERN;
    }
    public static boolean visible(VirtualModule m,String key){
        if (m.type().equals("energy_orb") && !ModuleFields.selfTargeting(m)
                && switch (key) {
                    case "target", "targetRange", "lineOfSight", "orbTracking" -> true;
                    default -> false;
                }) return false;
        if (key.equals("lineOfSight")) return switch (m.type()) {
            case "mortar" -> m.value("aimMode") == 1;
            case "arrow", "gun", "slash" -> m.value("shotAim") == 1;
            case "laser" -> m.value("laserAim") == 1;
            case "ground_strike" -> m.value("strikeMode") == 2;
            case "quake" -> m.value("quakeOrigin") == 1;
            case "sphere_blast", "freeze", "pulse" -> TargetCastOrigin.targeted(m);
            case "summoned_weapon" -> m.value("summonAim") == 1;
            default -> true;
        };
        if(key.equals("watchedPart")||key.equals("partBreakThreshold"))return m.listensToPart();
        if(m.type().equals("visual_shockwave")){
            if(List.of("filterColor","filterStrength","filterFadeIn","filterFadeOut").contains(key))return m.value("filterEnabled")==1;
            boolean patternEnabled = m.value("shockWaveEnabled") == 1;
            boolean shield = isDeployableShield(m);
            if(key.equals("shockInterval") && SphericalShield.held(m))return false;
            if (key.startsWith("sphere")) return patternEnabled && m.value("shockPattern")==SphericalShield.PATTERN;
            if (key.equals("visualSize") && m.value("shockPattern")==SphericalShield.PATTERN) return false;
            if (key.equals("shieldGlow")) return patternEnabled && (shield || m.value("shockPattern")==SphericalShield.PATTERN);
            if (key.startsWith("shield"))
                return patternEnabled && shield && (key.equals("shieldLayout") || m.value("shieldLayout")==0);
            if (shield && key.equals("visualSize")) return patternEnabled && m.value("shieldLayout")==1;
            if (key.equals("shockPattern")) return patternEnabled;
            if(key.equals("visualTrailScope"))return patternEnabled && m.value("shockPattern")==17;
            if(m.value("shockPattern")==17 && List.of("visualPlacement","visualStart","visualSize").contains(key))return false;
            boolean heat = m.value("shockPattern") == HeatHaze.PATTERN;
            if (key.startsWith("heat")) return heat && patternEnabled;
            if (heat && (key.startsWith("visual") || key.equals("shockDistortion")))
                return patternEnabled && (key.equals("visualSpeed") || key.equals("shockDistortion"));
            boolean sprite = m.value("shockPattern") == SpriteVisual.PATTERN;
            if (key.startsWith("sprite")) {
                if (!sprite || !patternEnabled) return false;
                return switch (key) {
                    case "spriteSize", "spriteHeight" -> false; // Edited together in the texture preview.
                    case "spritePeriod" -> m.value("spriteAnimation") == 1;
                    default -> true;
                };
            }
            if (sprite && key.startsWith("visual") && !key.startsWith("visualColor")) return false;
            if ((shield || sprite || heat) && List.of("shockContact", "contactDirection", "contactDistance", "contactCooldown", "shockMode", "shockInterval").contains(key)) return false;
            if(List.of("visualColor","visualSize","visualTime","visualSpeed","visualStart","visualPlacement","visualSymbol").contains(key)){
                if(PatternVisual.paired(m) && m.anchors().size()==2 && (key.equals("visualSize") || key.equals("visualStart")))return false;
                boolean world = patternEnabled && m.value("shockPattern") >= 2;
                if(key.equals("visualSymbol"))return world&&m.value("shockPattern")==8;
                if(!shield && List.of("visualStart","visualPlacement").contains(key)&&m.value("shockContact")==1)return false;
                return world;
            }
            if(List.of("shockRadialStrength","shockRadialTime","shockRadialClear").contains(key))return m.value("shockWaveEnabled")==1&&m.value("shockPattern")==1;
            if(List.of("shockRadius","shockReverse","shockExpansion","shockWidth","shockDistortion","shockBlur").contains(key))return m.value("shockWaveEnabled")==1&&m.value("shockPattern")==0;
            if(List.of("shockShake","shockShakeFrequency","shockShakeTime").contains(key))return m.value("shockShakeEnabled")==1;
            if(List.of("shockZoom","shockZoomTime").contains(key))return m.value("shockZoomEnabled")==1;
        }
        if(m.type().equals("summoned_weapon")){
            boolean many=m.value("summonCount")>1;int shape=(int)m.value("summonFormation");boolean line=shape==1||shape==6||shape==7;
            if(List.of("summonFormation","summonFormationRoll","summonFormationYaw","summonDeployGap").contains(key))return many;
            if(key.equals("summonRadius"))return many&&!line;
            if(key.equals("summonSpacing"))return many&&line;
            if(key.equals("summonFan"))return many&&shape==0;
        }
        if(m.type().equals("summoned_weapon")&&List.of("targetRange","summonTurnSpeed").contains(key))return m.value("summonAim")==1;
        if(m.type().equals("mortar")||m.type().equals("ground_strike")){
            if(List.of("impactParticles","impactSpreadMode","impactCount").contains(key))return m.value("impactVisual")==1;
            if(key.equals("impactSpreadRadius"))return m.value("impactVisual")==1&&m.value("impactSpreadMode")==1;
        }
        if(m.type().equals("damage_accumulation")){if(key.equals("accumThreshold"))return m.value("accumMode")==0;if(List.of("accumWindow","accumRequired","accumRepeat").contains(key))return m.value("accumMode")==1;}
        if(m.type().equals("signal_logic")&&key.equals("logicPulse"))return m.value("logicMode")==1;
        if(m.type().equals("slash")&&key.equals("burn"))return m.value("slashIgnite")==1;
        if(m.type().equals("freeze")){
            if(key.equals("targetMultiple"))return TargetCastOrigin.targeted(m);
            if(List.of("direction","startDistance").contains(key))return !TargetCastOrigin.targeted(m);
            if(key.equals("freezeRadius"))return m.value("fieldShape")==0;
            if(List.of("fieldLength","fieldWidth","fieldAngle","fieldPlacement").contains(key))return m.value("fieldShape")==1;
        }
        if(!m.type().equals("surface_field"))return true;
        if(List.of("fieldBlastDelay","blastDamage","blastBlocks","fieldBlastParticles","blastSound").contains(key))return m.value("fieldBlast")==1;
        if(key.equals("burn"))return m.value("fieldBurn")==1;
        if(key.equals("fieldRadius"))return m.value("fieldShape")==0;
        if(List.of("fieldLength","fieldWidth","fieldAngle","fieldPlacement").contains(key))return m.value("fieldShape")==1;
        return true;
    }
    private SurfaceFieldSettings(){}
}
