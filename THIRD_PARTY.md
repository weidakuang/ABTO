# Third-party provenance

C2ME: https://github.com/RelativityMC/C2ME-fabric/tree/276cf8d17fb7801023c23ee0cecdab29fce2877e

The initial port adapts the position-aware priority/ownership approach from `c2me-base/.../scheduler/SchedulingManager.java`. It keeps the vanilla generation dependency graph and uses conservative stage serialization. It is not the complete C2ME chunk-system rewrite or its OpenCL module. Upstream MIT notice is included in both jars. Further thread-fix ports must be listed here with their upstream paths.

Since 0.1.22, `minecraft/.../mixin/ImprovedNoiseMixin.java` ports the flattened
gradient/interpolation routine from `c2me-opts-math/src/main/java/com/ishland/c2me/opts/math/mixin/MixinPerlinNoiseSampler.java`
at the same commit. Vanilla coordinate rounding and the derivative path are retained.
`PerlinNoiseMixin.java` adapts the precision-wrap optimization from the neighboring
`MixinOctavePerlinNoiseSampler.java`; out-of-range/non-finite conversion retains vanilla
semantics. These are CPU math optimizations, not the density function compiler or OpenCL.
The GameTest compares transformed production methods against original runtime class files
loaded without Mixin (835,605 bitwise comparisons across two RNGs and six seeds).

Since 0.1.26 an opt-in arithmetic density compiler adapts the JVM-emitter approach
from `c2me-opts-dfc/.../gen/jvm/emitters/BinaryNodeBytecodeEmitters.java` at the same
commit. It compiles only recognized vanilla arithmetic nodes at native cache
boundaries; native noise, cache/interpolation wrappers and bulk ordering remain.
The bounded hidden-class templates and temporary array arena are ABTO integration
code, not the full upstream DFC. MIT attribution is retained in the source and jars.
It is experimental until bitwise parity, native-field comparisons and actual speed
measurements pass; no OpenCL, JNI or launcher module flags are required.

0.1.41 additionally adapts `c2me-opts-dfc/.../gen/jvm/emitters/misc/RangeChoiceNodeBytecodeEmitter.java`
from that pinned commit. The scalar/bulk branch layout preserves vanilla NaN and
inclusive/exclusive comparisons. Unlike upstream's same-node shortcut, ABTO
re-evaluates a selected branch even when it is the input node, retaining native
cache call order. This expands the experimental compiler; it is still not the
complete upstream DFC and remains disabled by default.

0.1.44 adapts the F32 method-splitting and interpolation approach from
`c2me-opts-dfc/.../gen/jvm/emitters/misc/SplineNormalNodeBytecodeEmitter.java`
at the same commit. ABTO emits native-equivalent binary interval decisions and
retains 26.2's `ContextProvider.fillAllDirectly` behavior. Coordinate functions
remain instance-bound native functions; shapes/constants alone are shared in a
bounded hidden-class template map. The MIT notice is retained in SplineCompiler.
This extends the opt-in compiler; it is not the complete upstream noise/router compiler.

Since 0.1.32, `AquiferMixin.java` adapts center preloading and method splitting
from `c2me-opts-worldgen-vanilla/.../mixin/aquifer/MixinAquiferSamplerImpl.java`
at the pinned commit. ABTO retains vanilla 26.2 pressure calculations, tie ordering,
fluid tick decisions and debug-fluid behavior. Decoded absolute coordinates preserve
native BlockPos wrapping; custom RNG factories retain lazy evaluation order.
The GameTest compares against the original Aquifer nest loaded without Mixin.

Since 0.1.34, `RandomizedStateProviderMixin.java` ports the local-property binding
fix from `c2me-fixes-worldgen-threading-issues/.../mixin/threading/MixinRandomizedIntBlockStateProvider.java`.
`TemplatePaletteMixin.java` ports the synchronized palette cache from the neighboring
`MixinStructurePalettedBlockInfoList.java`, extending the same monitor to 26.2's lazy
jigsaw list. Both use the pinned commit and retain the upstream MIT notice.
Concurrent production objects are tested against original vanilla class files.
`FeatureStepCache` is an ABTO synchronization wrapper around the external Forge
ClearableLazy API; it serializes feature-list publication/invalidation, without
copying Forge implementation code or serializing decoration bodies.

No Hassium or NotEnoughBandwidth implementation code is incorporated.

Jimfs 1.3.2: https://github.com/google/jimfs (Apache-2.0). The client embeds Jimfs
to supply temporary RAM-only paths to the vanilla generation context. The server
also embeds it for independent pristine-baseline reconstruction. Its license
is included as META-INF/LICENSE-JIMFS.txt (the dependency jar omits the license text). There is no disk-backed candidate world
and no route/history cache. Test observers and GameTest fixtures are excluded from
both published jars; the RAM generation backend is production code shared by both sides.

Minecraft and Forge are external runtime dependencies; neither is redistributed
inside the ABTO jars. Java 25 is required. Mixin 0.8.7's recognized compatibility
label is JAVA_21; the compiler/toolchain and final bytecode target remain Java 25.

ProGuard 7.8.2 is a build tool only, not embedded in either jar. Its processing does
not change the license of the input program. Official documentation:
https://www.guardsquare.com/manual/faq

0.1.36 additionally adapts `c2me-opts-allocs/.../surfacebuilder/MixinMaterialRulesSequenceBlockStateRule.java` from the same pinned commit into SurfaceSequence/SurfaceSequenceMixin. Native rule order and short-circuit behavior are preserved; only Guava ImmutableList instances take the array path. Mutable/custom lists use the original method. The MIT notice is retained in both source files.

0.1.45 extends the experimental density compiler with native Noise, Shift/ShiftA/ShiftB,
ShiftedNoise and YClampedGradient expression emitters. The direct bound sampler and
coordinate-expression approach follows the pinned C2ME
`c2me-opts-dfc/src/main/java/com/ishland/c2me/opts/dfc/common/gen/jvm/emitters/misc/GenericShiftedNoiseNodeBytecodeEmitter.java`.
ABTO retains native 26.2 noise sampling and bulk context traversal; it does not copy
the upstream bulk coordinate-array evaluation, which would change ABTO's observable
native provider/cache order. World noise holders remain instance bindings, not static
template data. The MIT notice remains in DensityCompiler. Noise/spline compilation
is still experimental and disabled by default pending whole-world speed acceptance.

0.1.49 additionally adapts the balanced scalar comparison layout from
`c2me-opts-dfc/src/main/java/com/ishland/c2me/opts/dfc/common/gen/jvm/emitters/misc/IntervalSelectNodeBytecodeEmitter.java`
at the same pinned commit. ABTO preserves the native batch-input pass followed by
per-index branch evaluation; it does not use upstream's bulk-to-scalar delegation.
Native cache objects remain opaque bindings. Invalid/oversized interval tables
remain native. Attribution remains in DensityCompiler; this is still a partial,
experimental DFC, disabled by default.

The 0.1.50 surface-search extension adapts the loop layout from
`c2me-opts-dfc/src/main/java/com/ishland/c2me/opts/dfc/common/gen/jvm/emitters/misc/FindTopSurfaceNodeBytecodeEmitter.java`
at the same pinned commit. ABTO preserves native 26.2's initial early return,
inclusive lower-bound sample, immutable SinglePointContext per iteration, integer
overflow and NaN comparison behavior. Bulk evaluation delegates to the original
native function/provider rather than upstream's bulk-to-scalar conversion. The
MIT notice remains in DensityCompiler; the experimental default remains off.

The subsequent climate integration follows the six-channel coverage in the same pinned
C2ME `c2me-opts-dfc/.../mixin/MixinNoiseConfig.java`. ABTO uses its existing MIT-attributed
compiler and lazy worker-only per-RandomState publication, preserving native cache leaves.
It does not replace the entire upstream router compiler or change the experimental default.

0.1.52 adds an explicit compiled interpolation entry following the pinned C2ME
`c2me-opts-dfc/.../mixin/MixinChunkNoiseSamplerDensityInterpolator.java` fast-cache
design. The last-XY partial interpolation reuse is an ABTO extension, retaining
26.2's original x/y/z floating-point operation order and native fallback. It does
not port upstream coordinate-array providers or change unknown provider identity.
MIT attribution is retained in CompiledInterpolatorMixin and DensityCompiler.

The unreleased Cache2D extension follows the same pinned C2ME
`c2me-opts-dfc/.../gen/jvm/emitters/misc/CacheLikeNodeBytecodeEmitter.java`
and `.../mixin/MixinChunkNoiseSamplerCache2D.java` hit/miss + compiled delegate
design. ABTO keeps the existing native cache object, publishes the key before
delegate evaluation to preserve native exception/reentrant state, and compares
keys rather than reserving a NaN payload as a miss sentinel. Bulk calls still
use the original native function/provider path. The MIT notice remains in
DensityCompiler; no default change or complete-DFC claim is made.

The unreleased fixed-bound extension adapts the constant-limit layout of
`c2me-opts-dfc/.../gen/jvm/emitters/BinaryNodeBytecodeEmitters.java`
(`MinShortNodeEmitter` / `MaxShortNodeEmitter`) at the same pinned commit.
ABTO adds an exact-native-type immutability proof before specializing a limit;
unknown or mutable bound providers retain their original call position, including
empty bulk evaluations and exceptions. Native 26.2 bulk/provider order remains.
The proof is local to one compilation, and only constants enter shared templates.
The overall density compiler remains experimental and disabled by default.

The unreleased CacheOnce extension follows the pinned C2ME
`c2me-opts-dfc/.../gen/jvm/emitters/misc/CacheLikeNodeBytecodeEmitter.java`
cache-hit / compiled-delegate layout and consults
`.../mixin/MixinChunkNoiseSamplerCacheOnce.java`. ABTO preserves the original
26.2 owner identity, array/scalar counter precedence, counter publication before
evaluation, exception/reentry behavior and raw NaN payloads. It does not add
upstream's coordinate caching for foreign contexts. Bulk evaluation still calls
the original native function/provider. The extension remains independently
opt-in; the MIT notice is retained in DensityCompiler.

0.1.53 enables the previously opt-in base density/climate compiler after fixed-worker
same-JAR seed-0/42 controls and native parity checks. The CacheOnce, Cache2D and
fixed-bound extensions remain individually disabled by default. Unknown mod
combinations retain the compatibility gate. Historical default descriptions above
refer to the stated versions, not the current default. This remains a partial DFC
port; enabling it does not imply an OpenCL or complete chunk-system port.

The experimental `InterpolatorArrayMixin`, `InterpolatorArrayEntryMixin`, and `InterpolatorUpdateAccess` adapt
array iteration in `c2me-opts-dfc/src/main/java/com/ishland/c2me/opts/dfc/mixin/MixinChunkNoiseSampler.java`
(`interpolateY/X/Z` and `swapBuffers`) at the pinned commit. They preserve native
26.2 arithmetic in single-entry methods and retain coordinate/counter update order. ABTO adds
exact-native owner/list guards, an append-size refresh, and a default-off switch
`abto.experimentalInterpolatorArrays`. This does not include the upstream
per-cell bulk coordinate rewrite. Its MIT notice is included in the source and jars.
`WorldgenMixinPlugin` now excludes both array mixins at startup when the experiment
is disabled, preserving the native hot method bodies. An explicit diagnostic-only
property can restore the prior disabled hooks for same-artifact measurements.

Optional `PerlinOctavesMixin` common-octave experiment extends the same pinned
`c2me-opts-math/.../MixinOctavePerlinNoiseSampler.java` port with its specialized
three-coordinate loop. Unlike upstream's constructor amplitude snapshot, ABTO
reads the current exact DoubleArrayList backing array and retains native virtual
dispatch for sampler subclasses/custom lists. Extreme-octave 0*factor evaluation
is retained. The five-argument/derivative paths remain native. This is optional
CPU math, not the complete DFC or a GPU/native-library dependency.
`WorldgenMixinPlugin` applies this experimental mixin only when explicitly
enabled, leaving the native three-coordinate entry unchanged by default.

## Build tooling and license template

The Gradle Wrapper scripts and JAR come from Gradle. They are distributed under the
Apache License 2.0. See [Gradle](https://github.com/gradle/gradle) and the
[Apache 2.0 license text](minecraft/src/main/resources/META-INF/LICENSE-JIMFS.txt).
The ABTO license adapts [The Shop’s MITNC-1.0 template](https://github.com/the-shop/mitnc/blob/main/versions/MITNC-1.0/LICENSE)
with a noncommercial grant and a condition requiring downstream preservation.
Third-party terms continue to apply to third-party material.

## Local cache compression

ABTO calls the Java implementation from `at.yawk.lz4:lz4-java:1.10.1` provided by the Minecraft 26.2 runtime. The standalone core tests declare the same dependency. Neither ABTO mod JAR embeds the library. LZ4 is used for in-memory storage only.
