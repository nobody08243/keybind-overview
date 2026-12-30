#!/usr/bin/env python3
"""Keybind Overview 多版本构建脚本（结构与 Custom Block Highlight/multi/build_version.py 一致）。

    python build_version.py 1.21.11             # 构建，产物进 dist/keybind-overview-<版本>-mc1.21.11.jar
    python build_version.py 1.21.11 --offline   # 同上，但 gradle 走离线（依赖已在本地缓存时用）
    python build_version.py --list              # 列出全部支持的 Minecraft 版本
    python build_version.py --sync              # 把主工程 src/main 同步进 shared/（改完主工程后跑）
    python build_version.py --sync              # 把主工程 src/main 同步进 shared/（改完主工程后跑）

版本映射在 versions.json；共享源码在 shared/<group>/；单版本覆盖层在 overlays/<mc>/。
构建时会把 shared + overlays 合成一份临时 gradle 工程再跑，所以不会动 ../keybind-overview 主工程。

加新版本：往 versions.json 加一条，再把该版本需要改的源码放到 overlays/<mc>/java 或 /resources。
注意 Fabric Loom 1.19.x 要求 JVM >= 25，脚本默认用 JDK 27；用 KO_JAVA_HOME 可覆盖。
"""
import json
import os
import shutil
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
# multi/ sits next to the project; multiversion/ sits inside it - support both
_cand = os.path.join(os.path.dirname(HERE), "keybind-overview")
PROJ = _cand if os.path.isdir(_cand) else os.path.dirname(HERE)
SCRATCH = os.environ.get("KO_BUILD_DIR") or (
    r"C:/Users/nobody/AppData/Local/hermes/cache/scratch/ko_build"
    if os.name == "nt" else os.path.join(os.path.dirname(HERE), ".ko_build"))

VERSIONS = json.load(open(os.path.join(HERE, "versions.json"), encoding="utf-8"))

SETTINGS = """pluginManagement {
    repositories {
        maven { name = 'Fabric'; url = 'https://maven.fabricmc.net/' }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = 'keybind-overview'
"""

GRADLE_TMPL = """plugins {
    id 'net.fabricmc.fabric-loom-remap' version "${loom_version}"
}

version = project.mod_version
group = project.maven_group

base { archivesName = project.archives_base_name }

repositories {
    maven {
        url = "https://maven.terraformersmc.com/releases"
        content { includeGroup("com.terraformersmc") }
    }
}

dependencies {
    minecraft "com.mojang:minecraft:${project.minecraft_version}"
    mappings loom.officialMojangMappings()
    modImplementation "net.fabricmc:fabric-loader:${project.loader_version}"
    modCompileOnly "com.terraformersmc:modmenu:${project.modmenu_version}"
}

processResources {
    def version = project.version
    inputs.property "version", version
    filesMatching("fabric.mod.json") { expand "version": version }
}

def jv = __JV__
tasks.withType(JavaCompile).configureEach {
    it.options.release = jv
    it.options.encoding = "UTF-8"
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.toVersion(jv)
    targetCompatibility = JavaVersion.toVersion(jv)
}

jar {
    from("LICENSE") {
        rename { "${it}_${project.base.archivesName.get()}" }
    }
}
"""


NEWLOOM_TMPL = """plugins {
    id 'net.fabricmc.fabric-loom' version "${loom_version}"
}

version = project.mod_version
group = project.maven_group

base { archivesName = project.archives_base_name }

repositories {
    mavenCentral()
    maven {
        url = "https://maven.terraformersmc.com/releases"
        content { includeGroup("com.terraformersmc") }
    }
}

dependencies {
    minecraft "com.mojang:minecraft:${project.minecraft_version}"
    implementation "net.fabricmc:fabric-loader:${project.loader_version}"
    compileOnly "com.terraformersmc:modmenu:${project.modmenu_version}"
    compileOnly "org.lwjgl:lwjgl-glfw:3.4.1"
}

processResources {
    def version = project.version
    inputs.property "version", version
    filesMatching("fabric.mod.json") { expand "version": version }
}

def jv = __JV__
tasks.withType(JavaCompile).configureEach {
    it.options.release = jv
    it.options.encoding = "UTF-8"
    it.options.compilerArgs += ["-Xmaxerrs", "1000", "-Xmaxwarns", "1000"]
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.toVersion(jv)
    targetCompatibility = JavaVersion.toVersion(jv)
}

jar {
    from("LICENSE") {
        rename { "${it}_${project.base.archivesName.get()}" }
    }
}
"""


def base_version():
    """mod_version from the main project, so bumping it in one place is enough."""
    for line in open(os.path.join(PROJ, "gradle.properties"), encoding="utf-8"):
        if line.startswith("mod_version="):
            return line.split("=", 1)[1].strip()
    raise SystemExit("mod_version not found in ../keybind-overview/gradle.properties")


def props(key, v):
    return "\n".join([
        "org.gradle.jvmargs=-Xmx2G",
        "org.gradle.parallel=true",
        "org.gradle.configuration-cache=false",
        "mod_version=%s+mc%s" % (base_version(), key),
        "minecraft_version=" + v["mc"],
        "loader_version=" + v["loader"],
        "loom_version=" + v["loom"],
        "modmenu_version=" + v.get("modmenu", ""),
        "maven_group=com.keybindoverview",
        "archives_base_name=keybind-overview",
        "",
    ])


def reset(outdir):
    """Best-effort clean of the scratch project.

    Deletion can be refused (a trash shim, a locked gradle daemon ...), so every step is
    tolerated and the copies below overwrite instead of assuming an empty directory.
    """
    for sub in ("src", "build", ".gradle", "gradle.properties", "settings.gradle",
                "build.gradle", "LICENSE"):
        target = os.path.join(outdir, sub)
        try:
            if os.path.isdir(target):
                shutil.rmtree(target, ignore_errors=True)
            elif os.path.exists(target):
                os.remove(target)
        except OSError:
            pass


def prepare(key):
    v = VERSIONS[key]
    outdir = os.path.join(SCRATCH, key)
    reset(outdir)
    os.makedirs(outdir, exist_ok=True)
    srcmain = os.path.join(outdir, "src", "main")
    gdir = os.path.join(HERE, "shared", v["group"])
    shutil.copytree(os.path.join(gdir, "java"), os.path.join(srcmain, "java"), dirs_exist_ok=True)
    shutil.copytree(os.path.join(gdir, "resources"), os.path.join(srcmain, "resources"), dirs_exist_ok=True)
    ov = os.path.join(HERE, "overlays", key)
    if os.path.isdir(ov):
        for sub in ("java", "resources"):
            od = os.path.join(ov, sub)
            if os.path.isdir(od):
                shutil.copytree(od, os.path.join(srcmain, sub), dirs_exist_ok=True)

    fm = os.path.join(srcmain, "resources", "fabric.mod.json")
    j = json.load(open(fm, encoding="utf-8"))
    j["depends"]["minecraft"] = v["mcdep"]
    j["depends"]["fabricloader"] = v.get("loaderdep", ">=0.18.0")
    j["depends"]["java"] = ">=%d" % v.get("javav", 21)
    json.dump(j, open(fm, "w", encoding="utf-8"), ensure_ascii=False, indent="\t")

    # build.gradle packs LICENSE into the jar, so the scratch project needs it too
    lic = os.path.join(PROJ, "LICENSE")
    if os.path.isfile(lic):
        shutil.copy(lic, os.path.join(outdir, "LICENSE"))

    os.makedirs(outdir, exist_ok=True)
    os.makedirs(outdir, exist_ok=True)
    open(os.path.join(outdir, "gradle.properties"), "w", encoding="utf-8").write(props(key, v))
    open(os.path.join(outdir, "settings.gradle"), "w", encoding="utf-8").write(SETTINGS)
    tmpl = NEWLOOM_TMPL if v["mc"].startswith("26.") else GRADLE_TMPL
    open(os.path.join(outdir, "build.gradle"), "w", encoding="utf-8").write(
        tmpl.replace("__JV__", str(v.get("javav", 21))))
    return outdir


def gradle_cmd():
    env = os.environ.copy()
    explicit = os.environ.get("KO_GRADLE")
    if explicit:
        cmd = [explicit]
    elif os.name == "nt" and os.path.exists(r"D:/gradle/gradle-9.8.2/bin/gradle.bat"):
        cmd = [r"D:/gradle/gradle-9.8.2/bin/gradle.bat"]
    else:
        cmd = [shutil.which("gradle") or "gradle"]
    # Loom 1.19.x refuses to run on anything older than JVM 25
    jdk = os.environ.get("KO_JAVA_HOME")
    if not jdk and os.name == "nt":
        cand = r"D:/Program Files/Eclipse Adoptium/jdk-27.0.0.35-hotspot"
        if os.path.isdir(cand):
            jdk = cand
    if jdk:
        env["JAVA_HOME"] = jdk
        env["PATH"] = os.path.join(jdk, "bin") + os.pathsep + env.get("PATH", "")
    return cmd, env


def collect_jar(outdir, key):
    libs = os.path.join(outdir, "build", "libs")
    if not os.path.isdir(libs):
        return None
    for name in sorted(os.listdir(libs)):
        if not name.endswith(".jar"):
            continue
        if "-sources.jar" in name or "-dev.jar" in name or "-javadoc.jar" in name:
            continue
        dist = os.path.join(HERE, "dist")
        os.makedirs(dist, exist_ok=True)
        target = os.path.join(dist, "keybind-overview-%s-mc%s.jar" % (base_version(), key))
        shutil.copy(os.path.join(libs, name), target)
        return target
    return None


def sync():
    """Copy the main project's src/main into shared/<group>, so shared/ never goes stale."""
    groups = sorted({v["group"] for v in VERSIONS.values()})
    for g in groups:
        dst = os.path.join(HERE, "shared", g)
        if os.path.isdir(dst):
            shutil.rmtree(dst)
        os.makedirs(dst, exist_ok=True)
        shutil.copytree(os.path.join(PROJ, "src", "main", "java"), os.path.join(dst, "java"))
        shutil.copytree(os.path.join(PROJ, "src", "main", "resources"), os.path.join(dst, "resources"))
        print("synced shared/%s from %s" % (g, os.path.join(PROJ, "src", "main")))
    return 0


def sync():
    """Copy the main project's src/main into shared/<group>, so shared/ never goes stale."""
    groups = sorted({v["group"] for v in VERSIONS.values()})
    for g in groups:
        dst = os.path.join(HERE, "shared", g)
        if os.path.isdir(dst):
            shutil.rmtree(dst)
        os.makedirs(dst, exist_ok=True)
        shutil.copytree(os.path.join(PROJ, "src", "main", "java"), os.path.join(dst, "java"))
        shutil.copytree(os.path.join(PROJ, "src", "main", "resources"), os.path.join(dst, "resources"))
        print("synced shared/%s from %s" % (g, os.path.join(PROJ, "src", "main")))
    return 0


def main():
    args = sys.argv[1:]
    if not args or args[0] in ("-h", "--help"):
        print(__doc__)
        return 0
    if args[0] == "--sync":
        return sync()
    if args[0] == "--sync":
        return sync()
    if args[0] in ("-l", "--list"):
        for k, v in VERSIONS.items():
            print("%-10s %-16s %s" % (k, v["group"], v["loom"]))
        return 0

    key = args[0]
    if key not in VERSIONS:
        print("unknown version %r - try --list" % key)
        return 2
    offline = "--offline" in args

    outdir = prepare(key)
    cmd, env = gradle_cmd()
    tasks = ["build", "--console=plain", "-x", "test"]
    if offline:
        tasks.append("--offline")
    p = subprocess.run(cmd + tasks, cwd=outdir, env=env, capture_output=True)
    out = (p.stdout + p.stderr).decode("utf-8", "replace")
    log = os.path.join(SCRATCH, key + ".log")
    os.makedirs(SCRATCH, exist_ok=True)
    open(log, "w", encoding="utf-8").write(out)

    print("exit", p.returncode, "dir", outdir)
    lines = [l for l in out.splitlines()
             if ("error:" in l or "错误" in l or "BUILD" in l or "FAILURE" in l
                 or "Could not" in l or "A problem" in l or "> " in l or "Exception" in l)]
    print("\n".join(lines[-60:]))
    if p.returncode != 0:
        return p.returncode
    jar = collect_jar(outdir, key)
    if jar is None:
        print("build succeeded but no jar found in build/libs")
        return 1
    print("jar ->", jar, os.path.getsize(jar), "bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
