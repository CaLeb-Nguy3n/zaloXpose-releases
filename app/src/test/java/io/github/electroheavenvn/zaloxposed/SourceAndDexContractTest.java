package io.github.electroheavenvn.zaloxposed;

import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.MultiDexContainer;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.Assert.*;

public class SourceAndDexContractTest {
    private static final List<String> PRUNED = Arrays.asList(
        "FakeAdminHook", "FakeOwnerHook", "TestHook", "RestoreDevToolsMenuHook"
    );

    @Test
    public void sourceTree_prunesJunkHooksAndHardensManifestAndLogger() throws Exception {
        Path root = TestContracts.findRepoRoot();
        Path javaRoot = root.resolve("app/src/main/java/io/github/electroheavenvn/zaloxposed");
        List<Path> javaFiles;
        try (Stream<Path> s = Files.walk(javaRoot)) {
            javaFiles = s.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        assertFalse(javaFiles.isEmpty());

        for (String pruned : PRUNED) {
            boolean exists = javaFiles.stream().anyMatch(p -> p.getFileName().toString().equals(pruned + ".java"));
            TestContracts.requireOrAssume(!exists, "Pruned hook still present: " + pruned + ".java");
        }

        String manifest = new String(Files.readAllBytes(root.resolve("app/src/main/AndroidManifest.xml")), StandardCharsets.UTF_8);
        TestContracts.requireOrAssume(manifest.contains("android:allowBackup=\"false\""), "AndroidManifest allowBackup must be false");

        String helper = new String(Files.readAllBytes(javaRoot.resolve("utilities/CoreUtilityHelper.java")), StandardCharsets.UTF_8);
        TestContracts.requireOrAssume(!helper.contains("GetCurrentUserToken"), "CoreUtilityHelper.GetCurrentUserToken must be removed");

        String logger = new String(Files.readAllBytes(javaRoot.resolve("utilities/Logger.java")), StandardCharsets.UTF_8);
        TestContracts.requireOrAssume(logger.contains("verboseEnabled") || logger.contains("DEBUG") || logger.contains("isDebug"), "Logger.java must gate public logcat");
    }

    @Test
    public void dexContainer_containsLoaderAndExcludesPrunedHooksWhenBuilt() throws Exception {
        Path root = TestContracts.findRepoRoot();
        Path apk = root.resolve("app/build/outputs/apk/debug/app-debug.apk");
        if (!Files.isRegularFile(apk)) {
            TestContracts.requireOrAssume(false, "app-debug.apk not built yet: " + apk);
            return;
        }
        MultiDexContainer<? extends DexFile> container = DexFileFactory.loadDexContainer(apk.toFile(), Opcodes.getDefault());
        Set<String> descriptors = new HashSet<>();
        for (String entryName : container.getDexEntryNames()) {
            MultiDexContainer.DexEntry<? extends DexFile> entry = container.getEntry(entryName);
            if (entry == null) continue;
            for (ClassDef cd : entry.getDexFile().getClasses()) {
                descriptors.add(cd.getType());
            }
        }
        assertTrue("ZaloXposedLoader missing in DEX", descriptors.contains("Lio/github/electroheavenvn/zaloxposed/ZaloXposedLoader;"));
        for (String pruned : PRUNED) {
            boolean found = descriptors.stream().anyMatch(d -> d.endsWith("/" + pruned + ";"));
            TestContracts.requireOrAssume(!found, "Pruned hook class present in DEX: " + pruned);
        }
    }
}
