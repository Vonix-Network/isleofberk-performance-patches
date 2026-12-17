package network.vonix.isleofberkperformance.verification;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Resolves every Isle of Berk Mixin annotation against the original production JAR.
 *
 * <p>This fixture exists because source-string checks and dedicated-server boots do not verify
 * that a {@code @Redirect}/{@code @Inject} method selector exists or that a handler descriptor
 * matches the constructor actually called. Those mismatches fail only when the client loads
 * the target class.
 */
public final class MixinResolveFixture {
    private static final Pattern IMPORT = Pattern.compile("import\\s+([\\w.]+)\\.(\\w+);");
    private static final Pattern TARGET_CLASS = Pattern.compile("\\b(\\w+)\\.class\\b");
    private static final Pattern METHOD_SELECTOR =
            Pattern.compile("method\\s*=\\s*(?:\"([^\"]*)\"|\\{([^}]*)\\})");
    private static final Pattern AT_VALUE = Pattern.compile("value\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern AT_TARGET = Pattern.compile("target\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern ACCESSOR_FIELD = Pattern.compile("\"([^\"]+)\"");
    private static final Pattern HANDLER =
            Pattern.compile("(?:public|protected|private)\\s+(?:static\\s+)?([\\w.$<>\\[\\]?, ]+?)\\s+([\\w$]+)\\s*\\(([^)]*)\\)");
    private static final Pattern TSRG_ENTRY =
            Pattern.compile("^\\t([A-Za-z0-9_$<>]+) (\\([^)]*\\)\\S+) ([A-Za-z0-9_$]+)$");

    private static final Map<Path, Map<String, String>> JAVAP_CACHE = new HashMap<>();
    private static final Map<Path, String> OUTPUT_CACHE = new HashMap<>();
    private static final Map<String, Set<String>> TSRG = new HashMap<>();

    private MixinResolveFixture() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            throw new IllegalArgumentException("usage: MixinResolveFixture <original-isleofberk.jar>");
        }
        Path jar = Path.of(args[0]).toAbsolutePath();
        Path tsrgPath = Path.of("build/createMcpToSrg/output.tsrg");
        loadTsrg(tsrgPath);

        Path mixinDir = Path.of("src/main/java/network/vonix/isleofberkperformance/mixin");
        int files = 0;
        int targetClasses = 0;
        int selectors = 0;
        int newRedirects = 0;
        int invokeChecks = 0;
        int accessors = 0;

        try (ZipFile zip = new ZipFile(jar.toFile());
             var paths = Files.list(mixinDir)) {
            for (Path path : paths.sorted().toList()) {
                if (!path.getFileName().toString().endsWith(".java")) {
                    continue;
                }
                String source = Files.readString(path);
                List<String> targetNames = mixinTargets(source);
                if (targetNames.isEmpty()) {
                    continue;
                }
                Map<String, String> imports = imports(source);
                List<String> resolved = new ArrayList<>();
                for (String simple : targetNames) {
                    String fqcn = imports.get(simple);
                    if (fqcn != null && zip.getEntry(fqcn.replace('.', '/') + ".class") != null) {
                        resolved.add(fqcn);
                    }
                }
                if (resolved.isEmpty()) {
                    // Target lives outside Isle of Berk / Variant Loader; other gates cover it.
                    continue;
                }
                files++;
                Map<String, ClassInfo> classes = new LinkedHashMap<>();
                for (String fqcn : resolved) {
                    classes.put(fqcn, parseClass(fqcn, javap(jar, fqcn)));
                    targetClasses++;
                }

                for (AnnotationInfo annotation : annotations(source)) {
                    String field = annotation.kind.equals("Accessor")
                            ? firstGroup(ACCESSOR_FIELD, annotation.body)
                            : null;
                    if (annotation.kind.equals("Accessor")) {
                        require(field != null, path.getFileName() + ": Accessor without field name");
                        for (ClassInfo info : classes.values()) {
                            require(info.fields.contains(field),
                                    path.getFileName() + ": accessor field not found: " + field + " in " + info.fqcn);
                        }
                        accessors++;
                        continue;
                    }
                    if (!annotation.kind.equals("Redirect") && !annotation.kind.equals("Inject")
                            && !annotation.kind.equals("ModifyConstant")) {
                        continue;
                    }
                    List<String> selectorList = selectors(annotation.body);
                    for (String selector : selectorList) {
                        for (ClassInfo info : classes.values()) {
                            MethodInfo method = findMethod(info, selector);
                            require(method != null,
                                    path.getFileName() + ": method selector not found: " + selector
                                            + " in " + info.fqcn);
                            selectors++;
                        }
                    }
                    if (!annotation.kind.equals("Redirect")) {
                        continue;
                    }
                    String handlerSource = handlerAfter(source, annotation.end);
                    require(handlerSource != null, path.getFileName() + ": @Redirect has no handler method");
                    Matcher handler = HANDLER.matcher(handlerSource);
                    require(handler.find(), path.getFileName() + ": cannot parse @Redirect handler");
                    List<String> paramTypes = splitParams(handler.group(3));
                    AtInfo at = parseAt(annotation.body);
                    if (at == null) {
                        continue;
                    }
                    if (at.value.equals("NEW")) {
                        String handlerArgs = "(" + newParamsDescriptor(paramTypes) + ")";
                        String target = at.target;
                        String annotatedArgs = null;
                        if (target.startsWith("(")) {
                            int close = target.indexOf(')');
                            annotatedArgs = target.substring(0, close + 1);
                            String returned = target.substring(close + 1);
                            target = returned.substring(1, returned.length() - 1);
                        } else {
                            target = target.replace('.', '/');
                        }
                        require(annotatedArgs == null || annotatedArgs.equals(handlerArgs),
                                path.getFileName() + ": NEW target args " + annotatedArgs
                                        + " do not match handler args " + handlerArgs);
                        String ctorDesc = handlerArgs + "V";
                        for (ClassInfo info : classes.values()) {
                            MethodInfo method = findMethod(info, selectorList.get(0));
                            require(method != null,
                                    path.getFileName() + ": NEW redirect method missing " + selectorList.get(0));
                            String needle = target + ".\"<init>\":" + ctorDesc;
                            require(method.body.contains(needle),
                                    path.getFileName() + ": NEW redirect target " + needle
                                            + " not found in " + info.fqcn + "." + method.name + " — saw:\n"
                                            + invocationLines(method.body));
                            newRedirects++;
                        }
                    } else if (at.value.equals("INVOKE") && at.target != null) {
                        MemberRef ref = memberRef(at.target);
                        if (ref != null && (ref.owner.startsWith("com/GACMD/") || ref.owner.startsWith("net/minecraftforge/"))) {
                            for (ClassInfo info : classes.values()) {
                                MethodInfo method = findMethod(info, selectorList.get(0));
                                require(method != null,
                                        path.getFileName() + ": INVOKE redirect method missing " + selectorList.get(0));
                                Set<String> needles = new LinkedHashSet<>();
                                boolean sameClass = ref.owner.equals(info.fqcn.replace('.', '/'));
                                addInvokeNeedles(needles, ref, ref.name, sameClass);
                                Set<String> mappedNames = TSRG.get(ref.name + " " + ref.desc);
                                if (mappedNames != null) {
                                    for (String mapped : mappedNames) {
                                        if (!mapped.equals(ref.name)) {
                                            addInvokeNeedles(needles, ref, mapped, sameClass);
                                        }
                                    }
                                }
                                boolean found = false;
                                for (String needle : needles) {
                                    if (method.body.contains(needle)) {
                                        found = true;
                                        break;
                                    }
                                }
                                require(found,
                                        path.getFileName() + ": INVOKE redirect target " + needles
                                                + " not found in " + info.fqcn + "." + method.name + " — saw:\n"
                                                + invocationLines(method.body));
                                String invokeLine = invokeLine(method.body, needles);
                                int targetArgs = descriptorArgCount(ref.desc);
                                boolean isStatic = invokeLine != null && invokeLine.trim().startsWith("invokestatic");
                                int expectedParams = targetArgs + (isStatic ? 0 : 1);
                                require(paramTypes.size() == expectedParams,
                                        path.getFileName() + ": INVOKE redirect handler has " + paramTypes.size()
                                                + " params but target requires " + expectedParams
                                                + " (targetArgs=" + targetArgs + ", static=" + isStatic + ")");
                                invokeChecks++;
                            }
                        }
                    }
                }
            }
        }
        System.out.println("MixinResolveFixture: PASS (" + files + " sources, " + targetClasses
                + " target-class resolutions, " + selectors + " method selectors, " + newRedirects
                + " NEW redirect descriptors, " + invokeChecks + " INVOKE targets, " + accessors + " accessors)");
    }

    private static List<String> mixinTargets(String source) {
        List<String> result = new ArrayList<>();
        int start = source.indexOf("@Mixin");
        if (start < 0) return result;
        int open = source.indexOf('(', start);
        if (open < 0) return result;
        String body = balanced(source, open);
        Matcher matcher = TARGET_CLASS.matcher(body);
        while (matcher.find()) {
            result.add(matcher.group(1));
        }
        return result;
    }

    private static List<AnnotationInfo> annotations(String source) {
        List<AnnotationInfo> result = new ArrayList<>();
        for (String kind : List.of("Redirect", "Inject", "ModifyConstant", "Accessor")) {
            int from = 0;
            while (true) {
                int index = source.indexOf("@" + kind, from);
                if (index < 0) break;
                int probe = index + kind.length() + 1;
                while (probe < source.length() && Character.isWhitespace(source.charAt(probe))) probe++;
                if (probe >= source.length() || source.charAt(probe) != '(') {
                    from = probe;
                    continue;
                }
                int open = probe;
                String body = balanced(source, open);
                int end = open + body.length() + 2;
                result.add(new AnnotationInfo(kind, body, end));
                from = end;
            }
        }
        return result;
    }

    private static String handlerAfter(String source, int annotationEnd) {
        int brace = source.indexOf('{', annotationEnd);
        if (brace < 0) return null;
        String between = source.substring(annotationEnd, brace);
        Matcher matcher = HANDLER.matcher(between);
        return matcher.find() ? between : null;
    }

    private static List<String> selectors(String annotationBody) {
        List<String> result = new ArrayList<>();
        Matcher matcher = METHOD_SELECTOR.matcher(annotationBody);
        while (matcher.find()) {
            if (matcher.group(1) != null) {
                result.add(matcher.group(1));
            } else {
                Matcher strings = Pattern.compile("\"([^\"]*)\"").matcher(matcher.group(2));
                while (strings.find()) {
                    result.add(strings.group(1));
                }
            }
        }
        return result;
    }

    private static AtInfo parseAt(String annotationBody) {
        int at = annotationBody.indexOf("@At");
        if (at < 0) return null;
        int open = annotationBody.indexOf('(', at);
        if (open < 0) return null;
        String body = balanced(annotationBody, open);
        String value = firstGroup(AT_VALUE, body);
        String target = firstGroup(AT_TARGET, body);
        return value == null ? null : new AtInfo(value, target);
    }

    private static String invokeLine(String body, Set<String> needles) {
        for (String line : body.split("\\R")) {
            for (String needle : needles) {
                if (line.contains(needle)) return line.trim();
            }
        }
        return null;
    }

    private static int descriptorArgCount(String desc) {
        int open = desc.indexOf('(');
        int close = desc.indexOf(')');
        if (open < 0 || close < 0) return -1;
        int count = 0;
        int i = open + 1;
        while (i < close) {
            char c = desc.charAt(i);
            if (c == '[') {
                i++;
                continue;
            }
            if (c == 'L') {
                int semi = desc.indexOf(';', i);
                if (semi < 0) return -1;
                i = semi + 1;
                count++;
            } else {
                i++;
                count++;
            }
        }
        return count;
    }

    private static void addInvokeNeedles(Set<String> needles, MemberRef ref, String methodName, boolean sameClass) {
        String suffix = methodName + ":" + ref.desc;
        needles.add(ref.owner + "." + suffix);
        if (sameClass) {
            needles.add(" " + suffix);
        }
    }

    private static MemberRef memberRef(String descriptor) {
        if (!descriptor.startsWith("L")) return null;
        int semi = descriptor.indexOf(';');
        if (semi < 0) return null;
        int paren = descriptor.indexOf('(', semi);
        if (paren < 0) return null;
        return new MemberRef(descriptor.substring(1, semi), descriptor.substring(semi + 1, paren),
                descriptor.substring(paren));
    }

    private static String newParamsDescriptor(List<String> params) {
        StringBuilder descriptor = new StringBuilder();
        for (String raw : params) {
            String type = raw.trim().replaceAll("@\\w+(\\([^)]*\\))?\\s*", "");
            int lastSpace = type.lastIndexOf(' ');
            if (lastSpace > 0 && type.substring(lastSpace + 1).matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
                type = type.substring(0, lastSpace).trim();
            }
            int generic = type.indexOf('<');
            if (generic >= 0) type = type.substring(0, generic);
            type = type.replace("...", "[]").trim();
            switch (type) {
                case "float" -> descriptor.append('F');
                case "double" -> descriptor.append('D');
                case "int" -> descriptor.append('I');
                case "long" -> descriptor.append('J');
                case "boolean" -> descriptor.append('Z');
                case "byte" -> descriptor.append('B');
                case "short" -> descriptor.append('S');
                case "char" -> descriptor.append('C');
                case "String" -> descriptor.append("Ljava/lang/String;");
                default -> throw new AssertionError("Unsupported NEW redirect handler parameter type: " + raw);
            }
        }
        return descriptor.toString();
    }

    private static List<String> splitParams(String params) {
        List<String> result = new ArrayList<>();
        int depth = 0;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < params.length(); i++) {
            char c = params.charAt(i);
            if (c == '<' || c == '(') depth++;
            if (c == '>' || c == ')') depth--;
            if (c == ',' && depth == 0) {
                if (!current.toString().isBlank()) result.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (!current.toString().isBlank()) result.add(current.toString().trim());
        return result;
    }

    private static Map<String, String> imports(String source) {
        Map<String, String> imports = new HashMap<>();
        Matcher matcher = IMPORT.matcher(source);
        while (matcher.find()) {
            imports.put(matcher.group(2), matcher.group(1) + "." + matcher.group(2));
        }
        return imports;
    }

    private static ClassInfo parseClass(String fqcn, String javapOutput) {
        ClassInfo info = new ClassInfo(fqcn);
        String[] lines = javapOutput.split("\\R");
        String currentName = null;
        String currentDesc = null;
        StringBuilder body = null;
        boolean inMethod = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.startsWith("  ") && !line.startsWith("    ") && line.contains("(") && !line.contains("descriptor:")) {
                if (currentName != null) {
                    info.methods.add(new MethodInfo(currentName, currentDesc, body.toString()));
                }
                String trimmed = line.trim();
                int paren = trimmed.indexOf('(');
                String before = trimmed.substring(0, paren).trim();
                int space = before.lastIndexOf(' ');
                currentName = space >= 0 ? before.substring(space + 1) : before;
                if (currentName.contains(".")) {
                    currentName = "<init>";
                }
                currentDesc = null;
                body = new StringBuilder();
                inMethod = true;
                continue;
            }
            if (line.startsWith("    descriptor:") && inMethod) {
                currentDesc = line.substring(line.indexOf(':') + 1).trim();
                continue;
            }
            if (line.startsWith("  ") && !line.startsWith("    ") && line.endsWith(";")
                    && !line.contains("(") && line.contains(" ")) {
                // field declaration
                String field = line.trim();
                int semicolon = field.indexOf(';');
                String before = field.substring(0, semicolon).trim();
                int space = before.lastIndexOf(' ');
                if (space >= 0) {
                    info.fields.add(before.substring(space + 1));
                }
            }
            if (inMethod) {
                body.append(line).append('\n');
            }
        }
        if (currentName != null) {
            info.methods.add(new MethodInfo(currentName, currentDesc, body.toString()));
        }
        return info;
    }

    private static MethodInfo findMethod(ClassInfo info, String selector) {
        String name = selector;
        String desc = null;
        int paren = selector.indexOf('(');
        if (paren >= 0) {
            name = selector.substring(0, paren);
            desc = selector.substring(paren);
        }
        Set<String> mapped = desc == null ? null : TSRG.get(name + " " + desc);
        for (MethodInfo method : info.methods) {
            if ((method.name.equals(name) || (mapped != null && mapped.contains(method.name)))
                    && (desc == null || method.descriptor.equals(desc))) {
                return method;
            }
        }
        return null;
    }

    private static String invocationLines(String body) {
        StringBuilder lines = new StringBuilder();
        for (String line : body.split("\\R")) {
            if (line.contains("<init>") || line.contains("invoke")) {
                lines.append(line.trim()).append('\n');
            }
        }
        return lines.toString();
    }

    private static void loadTsrg(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            return;
        }
        for (String line : Files.readAllLines(path)) {
            Matcher matcher = TSRG_ENTRY.matcher(line);
            if (matcher.matches()) {
                TSRG.computeIfAbsent(matcher.group(1) + " " + matcher.group(2), k -> new LinkedHashSet<>())
                        .add(matcher.group(3));
            }
        }
    }

    private static String javap(Path jar, String fqcn) throws Exception {
        Map<String, String> cache = JAVAP_CACHE.computeIfAbsent(jar, k -> new HashMap<>());
        String cached = cache.get(fqcn);
        if (cached != null) return cached;
        Process process = new ProcessBuilder(
                "javap", "-classpath", jar.toString(), "-p", "-s", "-c", fqcn)
                .redirectErrorStream(true).start();
        String output;
        try (InputStream input = process.getInputStream()) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            input.transferTo(buffer);
            output = buffer.toString(StandardCharsets.UTF_8);
        }
        if (process.waitFor() != 0) {
            throw new IOException("javap failed for " + fqcn + ":\n" + output);
        }
        cache.put(fqcn, output);
        return output;
    }

    private static String balanced(String source, int openParen) {
        int depth = 0;
        boolean inString = false;
        for (int i = openParen; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '"' && (i == 0 || source.charAt(i - 1) != '\\')) {
                inString = !inString;
            }
            if (inString) continue;
            if (c == '(') depth++;
            if (c == ')') {
                depth--;
                if (depth == 0) {
                    return source.substring(openParen + 1, i);
                }
            }
        }
        throw new IllegalArgumentException("unbalanced parentheses");
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private record AnnotationInfo(String kind, String body, int end) {}
    private record AtInfo(String value, String target) {}
    private record MemberRef(String owner, String name, String desc) {}
    private record MethodInfo(String name, String descriptor, String body) {}

    private static final class ClassInfo {
        final String fqcn;
        final List<MethodInfo> methods = new ArrayList<>();
        final Set<String> fields = new LinkedHashSet<>();

        ClassInfo(String fqcn) {
            this.fqcn = fqcn;
        }
    }
}
