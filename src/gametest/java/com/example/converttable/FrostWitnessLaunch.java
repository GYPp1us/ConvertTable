package com.example.converttable;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Supplies the local test driver with the same Fabric development classpath for an independent observer JVM. */
final class FrostWitnessLaunch {
    private FrostWitnessLaunch() {}

    static void describe() {
        Path directory = Path.of(System.getProperty("convert_table.witnessDir"));
        var launch = new LinkedHashMap<String,Object>();
        launch.put("classpath", System.getProperty("java.class.path"));
        launch.put("java", ProcessHandle.current().info().command().orElseThrow());
        launch.put("productionRoots", FabricLoader.getInstance().getModContainer("convert_table").orElseThrow()
            .getOrigin().getPaths().stream().map(path -> path.toAbsolutePath().normalize().toString()).toList());
        var loader = new LinkedHashMap<String,String>();
        for (String name : List.of("fabric.development", "fabric.defaultModDistributionNamespace", "fabric.defaultMixinRemapType",
                "fabric.gameJarPath", "fabric.gameJarPath.client", "fabric.classPathGroups", "log4j.configurationFile", "log4j2.formatMsgNoLookups")) {
            if (System.getProperty(name) != null) loader.put(name, System.getProperty(name));
        }
        launch.put("loaderProperties", loader);
        List<String> args = ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
            .filter(arg -> arg.startsWith("-Dfabric.") || arg.startsWith("-Djava.library.path=") ||
                arg.startsWith("-Djava.awt.headless=") || arg.startsWith("--add-opens=") || arg.startsWith("--enable-native-access="))
            .toList();
        launch.put("vmArgs", args);
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("launch.json"), new Gson().toJson(launch));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
