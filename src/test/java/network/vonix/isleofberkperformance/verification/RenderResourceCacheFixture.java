package network.vonix.isleofberkperformance.verification;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import network.vonix.isleofberkperformance.internal.RenderResourceCache;

/** Deterministic contract fixture for the bounded 1.2 render-resource cache. */
public final class RenderResourceCacheFixture {
    private RenderResourceCacheFixture() {}

    public static void main(String[] args) {
        ResourceLocation modelA = RenderResourceCache.twoArg(
                "isleofberk", "geo/dragons/gronckle.geo.json");
        ResourceLocation modelB = RenderResourceCache.twoArg(
                "isleofberk", "geo/dragons/gronckle.geo.json");
        require(modelA == modelB, "known two-argument model resource must be reused");

        ResourceLocation glowA = RenderResourceCache.oneArg(
                "isleofberk:textures/dragons/night_fury/night_fury_glow.png");
        ResourceLocation glowB = RenderResourceCache.oneArg(
                "isleofberk:textures/dragons/night_fury/night_fury_glow.png");
        require(glowA == glowB, "known one-argument glow resource must be reused");

        ResourceLocation otherNamespace = RenderResourceCache.twoArg(
                "othermod", "textures/example.png");
        require("othermod".equals(otherNamespace.getNamespace()),
                "non-Isle-of-Berk namespace must preserve fallback behavior");

        ResourceLocation dynamic = RenderResourceCache.twoArg(
                "isleofberk", "textures/dynamic/variant.png");
        require("textures/dynamic/variant.png".equals(dynamic.getPath()),
                "unknown Isle-of-Berk paths must preserve fallback behavior");

        for (String oneArg : List.of(
                "isleofberk:textures/dragons/gronckle/meatlug.png",
                "isleofberk:textures/dragons/light_fury/light_fury.png",
                "isleofberk:textures/dragons/stinger/wildroar.png",
                "isleofberk:textures/dragons/terrible_terror/terror.png",
                "isleofberk:textures/dragons/triple_stryke/triple_stryke.png")) {
            require(RenderResourceCache.oneArg(oneArg) == RenderResourceCache.oneArg(oneArg),
                    "one-argument dragon texture must be reused: " + oneArg);
        }
        for (String twoArgPath : List.of(
                "textures/projectile/light_fury_blast.png",
                "textures/projectile/night_fury_blast.png",
                "textures/dragons/deadly_nadder/stormfly_membranes.png",
                "geo/egg/small_egg_model.geo.json",
                "geo/egg/medium_egg_model.geo.json",
                "geo/egg/large_egg_model.geo.json")) {
            require(RenderResourceCache.twoArg("isleofberk", twoArgPath)
                            == RenderResourceCache.twoArg("isleofberk", twoArgPath),
                    "two-argument render path must be reused: " + twoArgPath);
        }

        ResourceLocation otherOneArg = RenderResourceCache.oneArg("othermod:textures/x.png");
        require("othermod".equals(otherOneArg.getNamespace()),
                "one-argument non-Isle-of-Berk fallback must preserve behavior");

        System.out.println("RenderResourceCacheFixture: PASS (bounded known-path reuse and fallback preservation)");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
