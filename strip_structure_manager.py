"""Remove the structure-manager cache from Isle of Berk Performance Patches (v1.3.8 source)
so the cache can ship as the standalone Better Structure Manager instead.

Every edit asserts that its anchor was found: a silent no-op here would produce a jar that
still contains the mixin, which is exactly the thing we are removing.
"""
import os
import re

ROOT = 'C:/Users/Pargon/dev/iobpp-src'
J = os.path.join(ROOT, 'src/main/java/network/vonix/isleofberkperformance')
T = os.path.join(ROOT, 'src/test/java/network/vonix/isleofberkperformance/verification')


def read(p):
    with open(p, encoding='utf-8') as f:
        return f.read()


def write(p, s):
    with open(p, 'w', encoding='utf-8', newline='') as f:
        f.write(s)


def sub(path, old, new, label, count=1):
    s = read(path)
    if s.count(old) < count:
        raise SystemExit('ANCHOR MISSING (%s) in %s' % (label, os.path.basename(path)))
    s = s.replace(old, new, count)
    write(path, s)
    print('ok  %-42s %s' % (label, os.path.basename(path)))


# 1. mixin class
mixin = os.path.join(J, 'mixin/StructureManagerCacheMixin.java')
os.remove(mixin)
print('ok  deleted mixin class')

# 2. mixins.json
sub(os.path.join(ROOT, 'src/main/resources/isleofberkperformance.mixins.json'),
    '    "FlyNodeEvaluatorMixin",\n    "StructureManagerCacheMixin"\n',
    '    "FlyNodeEvaluatorMixin"\n',
    'mixins.json entry')

# 3. plugin: constant, helper, gate branch
plugin = os.path.join(J, 'IsleOfBerkPerformanceMixinPlugin.java')
sub(plugin,
    '    public static final String STRUCTURE_MANAGER_CACHE_MIXIN_SIMPLE_NAME = "StructureManagerCacheMixin";\n',
    '', 'plugin constant')
sub(plugin,
    '    public static boolean isStructureManagerCacheMixin(String mixinClassName) {\n'
    '        return STRUCTURE_MANAGER_CACHE_MIXIN_SIMPLE_NAME.equals(simpleMixinName(mixinClassName));\n'
    '    }\n\n',
    '', 'plugin helper')
sub(plugin,
    '        if (isStructureManagerCacheMixin(mixinClassName)) {\n'
    '            return !clientDist;\n'
    '        }\n',
    '', 'plugin gate branch')

# 4. config: field, builder block, refresh arg
cfg = os.path.join(J, 'config/PerformanceConfig.java')
sub(cfg, '    public static final ForgeConfigSpec.IntValue STRUCTURE_CACHE_MAX_ENTRIES;\n', '', 'config field')
s = read(cfg)
start = s.index('        STRUCTURE_CACHE_MAX_ENTRIES = builder')
end = s.index('.defineInRange("structure_cache_max_entries", 512, 64, 4096);', start)
end = s.index('\n', end) + 1
s = s[:start] + s[end:]
write(cfg, s)
print('ok  %-42s %s' % ('config builder block', os.path.basename(cfg)))
sub(cfg,
    '                SHOCK_PARTICLE_INTERVAL_TICKS.get(),\n'
    '                STRUCTURE_CACHE_MAX_ENTRIES.get()\n',
    '                SHOCK_PARTICLE_INTERVAL_TICKS.get()\n',
    'config refresh arg')

# 5. settings: constants, field, param, clamp, getter
st = os.path.join(J, 'internal/PerformanceSettings.java')
sub(st, '    private static final int STRUCTURE_CACHE_MIN = 64;\n'
        '    private static final int STRUCTURE_CACHE_MAX = 4096;\n\n', '', 'settings constants')
sub(st, '    private static volatile int structureCacheMaxEntries = 512;\n', '', 'settings field')
sub(st,
    '            int shockIntervalTicks,\n'
    '            int structureCacheEntries\n'
    '    ) {',
    '            int shockIntervalTicks\n'
    '    ) {',
    'settings overwrite param')
sub(st,
    '        structureCacheMaxEntries = clamp(structureCacheEntries, STRUCTURE_CACHE_MIN, STRUCTURE_CACHE_MAX);\n',
    '', 'settings clamp')
sub(st,
    '    public static int structureCacheMaxEntries() {\n'
    '        return structureCacheMaxEntries;\n'
    '    }\n\n',
    '', 'settings getter')

# 6. tests
os.remove(os.path.join(T, 'StructureManagerCacheFixture.java'))
print('ok  deleted StructureManagerCacheFixture')
mp = os.path.join(T, 'MixinPluginFixture.java')
sub(mp, '    private static final String STRUCTURE_CACHE_MIXIN = "StructureManagerCacheMixin";\n', '', 'fixture constant')
sub(mp,
    '        require(IsleOfBerkPerformanceMixinPlugin.isStructureManagerCacheMixin(STRUCTURE_CACHE_MIXIN),\n'
    '                "structure cache mixin name must remain explicit");\n',
    '', 'fixture assertion')

# 7. version
gp = os.path.join(ROOT, 'gradle.properties')
s = read(gp)
s = re.sub(r'(?m)^version=.*$', 'version=1.3.9-nomgr', s, count=1)
write(gp, s)
print('ok  version -> 1.3.9-nomgr')

# 8. residual references
hits = []
for root, dirs, files in os.walk(os.path.join(ROOT, 'src')):
    for f in files:
        p = os.path.join(root, f)
        try:
            if 'StructureManagerCache' in read(p) or 'structureCacheMaxEntries' in read(p):
                hits.append(os.path.relpath(p, ROOT))
        except (UnicodeDecodeError, OSError):
            pass
print('\nresidual references:', hits or 'none')
