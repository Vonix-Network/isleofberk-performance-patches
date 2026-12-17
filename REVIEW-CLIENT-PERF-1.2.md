# Isle of Berk Performance Patches — Client-Side Review (IoB 1.2.0)

**Review date:** 2026-12-16
**Scope:** original `isleofberk-1.2.0.jar` + the companion's full patch tree (`main` @ `598ba2a`, 1.3.7 snapshot; and `candidate/1.3.8-cache-successor` / release v1.3.8). Live server/modpack comparison was explicitly excluded by the owner.
**Artifacts inspected (SHA-256):**
- `isleofberk-1.2.0.jar` — `a4b17befb1350d6d4cd07d7fdfcb2b3cec37a5c501e1f4fb811946f3e971dfc0`
- `geckolib-forge-1.18-3.0.57.jar` — `b6d0954f7b777b43e72f202116c8ccbb1e37757a1142759303ab636a9077b8ba`

**Method:** Vineflower 1.10.1 decompile of both jars (~199 IoB classes, 791 GeckoLib classes), `javap -p -c` bytecode checks of every client-side mixin target, and manual review of all render/model/layer/particle/network/tick paths. Decompiled sources kept at `~/DEV/iob-performance-audit/` (`iob-src/`, `gecko-src/`). No live or build mutations were performed.

---

## 1. Executive summary

1. **The companion's client-side coverage is much narrower than its README implies, and 7 of its 13 dragon model-resource Mixins have a static descriptor mismatch** that should make Mixin fail when the client loads those dragon classes (details in §2.1). This was never caught because every recorded gate ran the dedicated server; client Mixin classes are `client` entries and are never applied there, and the fixtures only inspect source/original bytecode, not Mixin application.
2. **The largest remaining client-side cost is not rendering — it is the entity tick.** Every loaded dragon sends 4 client→server control packets **every tick, ridden or not** (`ADragonBase.updateClientControls`), every flying dragon sends a flap-state packet every tick, and every Stinger sends a ram-state packet every tick. The server handlers already discard the packets for dragons the sender is not riding. Gating the send side is behavior-preserving and removes the bulk of IoB's client network/CPU load. On top of that, `onGroundMechanics`/`airSpaceMechanics` allocate ~390 objects and issue ~196 block lookups **per flying dragon per tick** (client and server) while only the last loop iteration's value is ever observable.
3. **Per-frame client allocation gaps remain** in fixed-path resource lookups (FuryBolt texture, all three egg models' geo/anim, DeadlyNadder wing membranes), the per-frame `new AnimationBuilder()` chain in all 13 dragon animation predicates (258 call sites), and `new Random()` in the 7 particle constructors plus the shock-particle packet handler.
4. Everything below is classified by risk. Tier 1 items are behavior-preserving at the observable level and are safe to implement behind the existing companion. Tier 2 items are larger/riskier and should ship behind client config or an explicit experimental flag.

---

## 2. Existing client-side patch audit

### 2.1 Defect D1 (high confidence): 7/13 `*ModelResourceMixin` redirects do not match the bytecode

The Mixin plugin registers 13 dragon model-resource Mixins and skips all 13 only when `iobvariantloader` is present. With Variant Loader absent (stock IoB + GeckoLib, the project's stated compatibility cell), the Mixins apply to these classes. Bytecode in IoB 1.2.0 vs the handler signature:

| Mixin target | `getTextureLocation` constructor(s) actually called | Mixin handler | Result |
|---|---|---|---|
| `DeadlyNadderModel` | 2-arg ×12 | `(String,String)` | OK |
| `MonstrousNightmareModel` | 2-arg ×14 | `(String,String)` | OK |
| `NightFuryModel` | 2-arg ×7 | `(String,String)` | OK |
| `NightLightModel` | 2-arg ×11 | `(String,String)` | OK |
| `SkrillModel` | 2-arg ×13 | `(String,String)` | OK |
| `ZippleBackModel` | 2-arg ×11 | `(String,String)` | OK |
| `GronckleModel` | **1-arg ×11** | `(String,String)` | **mismatch** |
| `LightFuryModel` | **1-arg ×6** | `(String,String)` | **mismatch** |
| `StingerModel` | **1-arg ×7** | `(String,String)` | **mismatch** |
| `TerribleTerrorModel` | **1-arg ×10** | `(String,String)` | **mismatch** |
| `TripleStrykeModel` | **1-arg ×11** | `(String,String)` | **mismatch** |
| `SpeedStingerModel` | **no `new ResourceLocation` at all** (returns static constants) | `(String,String)` with default `require=1` | **0 injection points** |
| `SpeedStingerLeaderModel` | **no `new ResourceLocation` at all** | `(String,String)` with default `require=1` | **0 injection points** |

Evidence: the released v1.3.8 jar's `GronckleModelResourceMixin` annotation is literally `@Redirect(method="getTextureLocation(...)", at=@At(value="NEW", target="net/minecraft/resources/ResourceLocation"))` on a `(String,String)` handler, while `GronckleModel.getTextureLocation` in the IoB jar only invokes `<init>(Ljava/lang/String;)V` (`javap -p -c`). Mixin derives the constructor descriptor from the handler signature when the `target` has no descriptor, so the redirect fails its injection check; with `"injectors": {"defaultRequire": 1}` in `isleofberkperformance.mixins.json` this is an `InjectionError` when the class is mixin-transformed, not a silent skip. Because the client Mixin set is never loaded on a dedicated server, no recorded verification gate (server boot or Gradle fixtures) can catch it.

**Fix:** split the texture redirect per constructor form and use the existing one-arg cache: redirect `NEW ResourceLocation` with `(String)` handler → `RenderResourceCache.oneArg(String)`, and extend `RenderResourceCache.oneArg` with the missing entries. For `SpeedStingerModel`/`SpeedStingerLeaderModel`, delete the texture redirect (they need only geo+anim caching; texture is already a constant field). Add a Gradle fixture that parses the original jar and asserts for every `@Redirect` handler that the matched constructor/method descriptor exists in the named target method — the current fixtures only check source strings and original methods, not Mixin handler signatures.

### 2.2 Defect D2: fixed-resource caching is incomplete even where Mixins work

Missing from `RenderResourceCache` (called per frame in the render path):

- **one-arg map** has only 4 glow textures. Missing all 44 fixed `"isleofberk:textures/..."` used by `GronckleModel`, `LightFuryModel`, `StingerModel`, `TerribleTerrorModel`, `TripleStrykeModel` (the 5 broken Mixins above) — adding them is a prerequisite for the D1 fix. (`SpeedStinger*` constants are class-init only, no cache needed.)
- **two-arg map** missing per-frame render paths:
  - `FuryBoltModel.getTextureLocation` — 2 variants (`light_fury_blast.png`, `night_fury_blast.png`); `FuryBoltModelMixin` caches model+animation only. **Easy add.**
  - All egg models: `SmallEggModel`/`MediumEggModel`/`ADragonLargeEggModel` `getModelLocation` (and `getAnimationFileLocation` for Medium/Large; Small only has an animation Mixin). Egg geo paths `geo/egg/{small,medium,large}_egg_model.geo.json` + `stinger_egg_model.geo.json` (used by `ADragonLargeEggBase.getModelLocation`) and `animations/egg/nightfury.animation.json` are uncached. **Easy add.**
  - `DeadlyNadderWingLayer.getNadderEntityTexture` — 11 membrane textures allocated every frame for every rendered Nadder; no Mixin exists. **Easy add.**
  - `FireBoltModel` all three already covered; `NightFury/LightFuryGlowLayer` covered (but see D3); `BaseSaddleAndChestsLayer` covered.
  - `MonstrousNightMareFireArmor`/`SkrillSkillLayer` use `POWER_LOCATION` constants (no per-call RL allocation).
- `RenderResourceCache.oneArg`'s `default: return new ResourceLocation(value)` silently allocates on unknown paths; fine as fallback, but any newly added call site must be covered by a fixture list.

### 2.3 Defect D3: two "covered" client classes are dead code in stock IoB 1.2.0

`NightFuryGlowLayer`, `LightFuryGlowLayer`, and `LayerDragonRider` are never instantiated by any IoB renderer (`addLayer` only adds `BaseSaddleAndChestsLayer`, `DragonHeldItemLayer`, `DeadlyNadderWingLayer`, `SkrillSkillLayer`, `MonstrousNightMareFireArmor`). The glow-layer resource Mixins are harmless but give a false impression of coverage; Variant Loader may add layers of its own, so keep them but do not count them as active client work.

### 2.4 Existing client patches that look sound

- Particle render scratch (`IoBParticleRenderMixin`) matches all 7 particle classes: 4× `NEW Vector3f` and 3× `Camera.getPosition` per `render` (verified counts).
- `ClientPacketHandlerClassMixin` redirect counts (4× `getInstance`, 1× `getLevel().getEntity`, 1× `RegistryObject.get`) match the source method.
- `ClientMessageTameParticlesDragonMixin` 3× `getRandom` redirect matches.
- Renderer `getRenderType` head-cancel replacements and `BaseSaddleAndChestsLayerCacheMixin` match their target methods.
- `AnimationProcessorBoneCacheMixin` (GeckoLib bone index) is correctly scoped to `BaseDragonModel`; index validity checks (identity + duplicate-name prefix scan) are conservative.

### 2.5 Fixture gap

`RendererBytecodeFixture`, `MixinInventoryFixture`, etc. validate the original jar bodies and companion source strings. None verify that a Mixin's annotation handler signature actually resolves against the target class. A minimal `MixinResolveFixture` (walk mixins.json classes, reflect annotations, resolve handler descriptor against the jar method/ctor list) would have failed build for D1. Real client application still needs a client class-load smoke test.

---

## 3. New client-side candidate patches

### Tier 1 — behavior-preserving, high confidence, recommended now

**C1. Gate client control packets to the local player's vehicle.**
- Targets: `ADragonBase.updateClientControls()` (IoB `ADragonBase.java:882`; called from `m_8119_` at `:748-750` for every client-side dragon) and its override `TerribleTerror.updateClientControls()` (`TerribleTerror.java:431`).
- Current: 4 packets/tick/dragon (`ControlMessageJumping`, `Ability`, `SECONDAbility`, `GoingDown`), each `new` packet object + channel send, for every loaded dragon including wild ones.
- Server handlers (`ControlMessage*` handle methods) all require `player.getVehicle() == dragon` (TT handler requires owner/passenger relation), so unrider packets are already no-ops. Add an early `@Inject(HEAD, cancellable)`/`@Redirect` guard: only run when `this.getVehicle() != null && this.getVehicle() == Minecraft.getInstance().player` (or equivalently `player.getVehicle() == this`). Exact acceptance set preserved; dismount semantics unchanged (old post-dismount packets were rejected anyway).
- Optional second step (test carefully): send only on state change plus one tick after vehicle identity changes. Risk: server resets `isUsingAbility(false)` in `ADragonBaseFlyingRideableBreathUser.m_8119_` when fuel runs out while the client key is still held; a change-only sender would not restore it when fuel regenerates. Keep per-tick resend while riding, or add a low-rate resend (e.g. every 10 ticks) if still desired.
- Expected: removes ~80 packets/s per non-ridden dragon on every client; also removes the server-side main-thread packet decode/`getEntity` work.

**C2. Gate the Stinger ram packet to the local rider.**
- Target: `Stinger.m_8119_` (`Stinger.java:237-241`) sends `MessageStingerMovingForRam` every tick for every client-side Stinger. Handler requires `player.getVehicle() instanceof Stinger && stinger.getOwner() == player`. Same vehicle guard as C1.

**C3. Make the flap-state packet change-driven.**
- Target: `ADragonBaseFlyingRideable.m_8119_` (`:404-408`) sends `MessageDragonFlapSounds(shouldPlayFlapping(), id)` every tick for every client-side flying dragon.
- The server handler only stores the boolean into synced `IS_FLAPPING`; client predicate already computes it locally. Track last-sent `(boolean,id)` per entity and send only when changed (plus when entity id/vehicle context changes); output state sequence is identical, packet count drops from 20/s/dragon to near zero. (`MessageDragonFlapSounds` has no vehicle check on the server, so do not vehicle-gate here — change-gating is the safe form.)

**C4. Rewrite the block-scan mechanics loops with exact semantics.**
- Targets: `ADragonBase.onGroundMechanics` (`:803`), `ADragonBase.airSpaceMechanics` (`:781`), `ADragonBaseFlyingRideable.onGroundMechanics` (`:416`), `TerribleTerror.onGroundMechanics` (`:813`).
- The flying override loops 7×7 = 49 iterations, allocating 4 `BlockPos` + 4 `Vec3` (`pos.add`) per iteration (≈392 objects/tick/dragon) and calling `level.getBlockState` 4× per iteration (≈196 lookups), then writing `setIsDragonOnGround` 49×. Base version: 9 iterations ×4 lookups for `airSpaceMechanics`, 3 `BlockPos` + 9 lookups (with repeated calls) for `onGroundMechanics`.
- Each iteration unconditionally overwrites the flag from its own 4 lookups; only the last iteration's value is ever observable (flag is synced data flushed at tick end). Exact rewrite: evaluate the final iteration's 4 positions once (or loop with reused `BlockPos.MutableBlockPos` and skip the redundant assignments), with the same predicate. Same final synced value, same tick ordering; removes ~99% of the allocations/lookups. Apply to client and server (both tick the same method).
- Verification: parameterized fixture comparing old/new boolean for random block-solidity matrices.

**C5. Make `getThroatPos` lazy in projectile-user tick.**
- Target: `ADragonBaseFlyingRideableProjUser.m_8119_` (`:89-131`) computes `Vec3 throat = getThroatPos(this)` unconditionally every tick for every client and server dragon of this family, then only uses it inside `if (canFireProj())` under a rider. All `getThroatPos` overrides are pure (no RNG, no state). Move the call into the rider branch; identical behavior, removes 2 `Vec3` + trig per tick per dragon.
- Same pattern check: `BreathUser.m_8119_` already computes it only when ridden; no change needed.

**C6. Remove per-tick stream allocation.**
- Target: `ADragonRideableUtility.m_8119_` (`:680`): `this.m_20197_().stream().iterator().next() instanceof ADragonBase ...` allocates Stream+Spliterator+iterator every tick while carrying passengers on both sides. Replace with `Entity first = list.isEmpty() ? null : list.get(0);` exact equivalent.

**C7. Replace `new Random()` on client hot paths.**
- 7 particle constructors (`FireBoltParticle`, `FireCoatParticle`, `FlameParticle`, `FuryBoltParticle`, `GasParticle`, `SkrillLightningParticle`, `SkrillSkillParticle`): `Random random = new Random()` only chooses `rotation`/`isFlipped`. Use `this.f_107223_` (the particle's existing `RandomSource`, already used for lifetime) or `ThreadLocalRandom.current()`. Note: using `f_107223_` shifts that particle's subsequent RNG draws vs upstream (visual only: sprite/rotation/flip); `ThreadLocalRandom.current()` keeps draws independent and removes the `java.util.Random` constructor's `AtomicLong` seed contention. Recommend `ThreadLocalRandom` for zero-behavior-change.
- `ClientPacketHandlerClass.handleSpawnShockParticles` (`:18`): `new Random()` per shock packet → `ThreadLocalRandom.current()` (same uniform `nextFloat` semantics). Existing lookup-reuse Mixin already wraps the rest of this method.
- `TripleStryke.m_6674_` (`:551`): `new Random()` per bite interaction; low frequency, same replacement optional.

**C8. Complete and repair resource caching (D1+D2).**
- Add per-constructor-form redirects for the 5 one-arg models; delete the 2 invalid texture redirects; extend `RenderResourceCache.oneArg` with the 44 namespaced texture strings; add two-arg entries for `FuryBoltModel` texture, 4 egg geo paths, 2 egg animations, 11 Nadder membranes; add Mixins for `FuryBoltModel` texture, the 3 egg model classes (model+animation), and `DeadlyNadderWingLayer` texture. All these methods return true constants for a fixed IoB version; no behavior change.

### Tier 2 — high impact, larger change; gate behind client config or an explicit experimental flag

**C9. Eliminate per-frame `AnimationBuilder` allocations (258 call sites).**
- IoB's `basicMovementController`/ability predicates build `new AnimationBuilder().addAnimation("...", loop)` on every invocation; GeckoLib calls the predicate from `AnimationController.process` during `GeoEntityRenderer.render` → every rendered frame, per controller, per dragon (up to two controllers each). 258 sites across the 13 dragon classes (e.g. TripleStryke 29, ZippleBack/Gronckle/DeadlyNadder 25, NightFury 23).
- `AnimationController.setAnimation` only compares `builder.getRawAnimationList()` by value and stores the builder reference; it never mutates the builder. A shared immutable builder per `(animationName, loopType)` is therefore safe.
- Mechanically hard from a Mixin: `@Redirect(NEW AnimationBuilder)` has no arguments to choose the cached instance. Feasible approaches:
  1. `@Redirect` on `NEW AnimationBuilder` → returns a per-thread scratch singleton; paired `@Redirect` on `AnimationBuilder.addAnimation(String, ILoopType)` → ignores the scratch receiver and returns the interned builder for `(name, loop)` from a static cache. This requires that all IoB chains contain a single `addAnimation` call (verify; current source uses one per line) and needs an apply-time test that no chain returns an interned builder into another mutating call.
  2. Enumerate the per-dragon predicate methods and inject a cached lookup at each call site (hand-written or generated Mixin selectors); deterministic because IoB is pinned to 1.2.0.
- Risks: shared `Animation` objects from `model.getAnimation` already get their `loop` field written by GeckoLib on transitions; sharing builders does not add mutation, but verify no GeckoLib version in the support range stores the builder itself and later calls `addAnimation`. Add fixture asserting interned builder lists equal the freshly built lists for every literal pair.
- Impact scales with rendered dragons × FPS; this is the main remaining per-frame GC source after the existing particle/resource work.

**C10. Fire-armor / skill overlay RenderType creation (measure first).**
- `MonstrousNightMareFireArmor.render` and `SkrillSkillLayer.render` build `RenderType.m_110436_(POWER_LOCATION, uOffset, vOffset)` every frame with continuously scrolling offsets while the ability is active. If mapped factory is a non-memoized dynamic type, this allocates a RenderType + shard objects per frame per dragon. Candidate: cache a small ring of RenderTypes per quantized offset (visual quantization risk), or confirm the factory is already memoized. Not recommended without profiling evidence.

**C11. Camera raycast allocations while riding (low-medium).**
- `DragonCameraEvent.getMaxZoom` does 8 `new Vec3` pairs + `ClipContext` + `HitResult` per camera setup frame for third-person riding. Only while riding; candidate for scratch math or reduced ray count would change collision behavior — defer unless measured.

**C12. Per-tick string work on TerribleTerror.**
- `TerribleTerror.m_8119_` (`:664`) calls `ChatFormatting.stripColor(getName().getString())` every tick for every TerribleTerror on both sides, then compares 8 literals. Gate on `hasCustomName()` or cache the stripped string keyed by the component; default names cannot match the quirky-name list in practice, but keep a fixture for the custom-name path. Low impact.

**C13. Registry lookups in per-tick projectile/particle paths.**
- `ModParticles.*.get()` inside `SkrillLightning`/`ZipBreathProjectile`/`FireBreath*` tick/particle emitters (`GasAoEEmitter`, `LightningAoEEmitter`) and `Skrill.m_8119_`/`MonstrousNightmare.m_8119_`; `ModSounds.*.get()` in sound getters. Each is a registry map lookup per call (per tick per projectile). Could cache with `@Redirect` on `RegistryObject.get` in those methods, or leave — low impact relative to C1–C9.

### Tier 3 — do not do

- Do not overwrite GeckoLib `GeoEntityRenderer` / `AnimationController` internals beyond the existing bone-index and passenger hooks; too broad for a companion and affects other GeckoLib mods.
- Do not change client animation cadence / skip `setLivingAnimations` per frame; visual transitions depend on per-frame predicate evaluation.
- Do not client-gate rendering of glow/saddle layers or skip server-synced flags (`ON_GROUND`, `AIR_SPACE`); prediction and NBT persistence would drift.
- Do not change particle visual cadence (egg/ShockEffect) further on the client; those are gameplay-visible and already configurable server-side.

---

## 4. Verification plan for client work

1. **Mixin resolve fixture (must-have before touching client mixins):** load the original IoB/GeckoLib jars with ASM, parse `isleofberkperformance.mixins.json`, reflect each Mixin class's `@Redirect/@Inject/@ModifyConstant`, and assert the handler descriptor matches at least one injection point in the named target method/class. Fail the build on the D1 class of defect.
2. **Client class-load smoke test:** run a real Forge 1.18.2 client (or headless Xvfb client) with IoB + GeckoLib + companion, force-load every mixin target (renderers/models/particles) and fail on any `MixinTransformerError`/`InjectionError` or missing refmap. The existing server boot tests cannot cover `client` mixin entries.
3. **Behavior fixtures:** for C4, table-driven old-vs-new boolean equivalence over block-solidity combinations; for C3/C1, packet-sequence fixture showing identical server-visible state transitions with reduced packet counts; for C8, cache-bytecode fixture asserting all constant paths return the cached instance.
4. **Runtime sanity when a client is available:** render each dragon type once, trigger every breath/ability, verify no `InjectionError`, no missing-texture/flicker changes, then compare GC allocation rate (JFR `jdk.ObjectAllocationSample`) before/after for C9.

---

## 5. Suggested priority order

1. Fix D1 (7 broken Mixins) + add resolve fixture — *correctness/crash risk before anything else.*
2. C1, C2, C3, C4, C5, C6 — all Tier 1 tick/network wins, no config needed.
3. C8 completeness (membranes, egg models, FuryBolt texture) — cheap, merges with the D1 fix.
4. C7 particle/packet `Random` cleanup.
5. C9 motion-builder interning behind a client config flag after fixtures + a real client smoke test.
6. Re-measure before considering C10–C13.
