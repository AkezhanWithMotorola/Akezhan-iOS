use std::{env, path::Path, process::Command};

fn main() {
    clips();
    let gnu = env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") && env::var("CARGO_CFG_TARGET_ENV").as_deref() == Ok("gnu");
    let mut b = cc::Build::new();
    b.cpp(true).std("c++20").opt_level(2).warnings(false);
    // Everything the C++ part needs goes into the one file: nobody has to have its libraries.
    if gnu {
        b.cpp_link_stdlib(None);
    }
    for f in ["ears", "plan", "engine"] {
        b.file(format!("engine/{f}.cpp"));
    }
    b.compile("akehook_engine");
    println!("cargo:rerun-if-changed=engine");
    println!("cargo:rerun-if-changed=build.rs");
    if env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        if gnu {
            for l in ["stdc++", "winpthread"] {
                let out = b.get_compiler().to_command().arg(format!("-print-file-name=lib{l}.a")).output().expect("the compiler");
                let file = String::from_utf8_lossy(&out.stdout).trim().to_owned();
                println!("cargo:rustc-link-search=native={}", Path::new(&file).parent().unwrap().display());
                println!("cargo:rustc-link-lib=static:-bundle={l}");
            }
        }
        for l in ["ole32", "winmm"] {
            println!("cargo:rustc-link-lib={l}");
        }
        icon();
    }
}

/// The icon and the name which Windows shows for the file.
fn icon() {
    let out = env::var("OUT_DIR").unwrap();
    let rc = format!("{out}/akehook.rc");
    let v = env::var("CARGO_PKG_VERSION").unwrap();
    let ico = Path::new(&env::var("CARGO_MANIFEST_DIR").unwrap()).join("assets/icon.ico");
    let text = format!(
        "1 ICON \"{}\"\n1 VERSIONINFO\nFILEVERSION {n},0\nPRODUCTVERSION {n},0\nBEGIN\nBLOCK \"StringFileInfo\"\nBEGIN\nBLOCK \"040904b0\"\nBEGIN\nVALUE \"FileDescription\", \"AkeHook\"\nVALUE \"ProductName\", \"AkeHook\"\nVALUE \"FileVersion\", \"{v}\"\nVALUE \"ProductVersion\", \"{v}\"\nVALUE \"LegalCopyright\", \"GPL-3.0\"\nEND\nEND\nBLOCK \"VarFileInfo\"\nBEGIN\nVALUE \"Translation\", 0x409, 1200\nEND\nEND\n",
        ico.display().to_string().replace('\\', "/"),
        n = v.replace('.', ",")
    );
    std::fs::write(&rc, text).unwrap();
    for tool in ["x86_64-w64-mingw32-windres", "windres"] {
        if Command::new(tool).args([&rc, "-O", "coff", "-o", &format!("{out}/akehook_rc.o")]).status().is_ok_and(|s| s.success()) {
            println!("cargo:rustc-link-arg-bins={out}/akehook_rc.o");
            return;
        }
    }
    println!("cargo:warning=no windres: the file will have no icon");
}

/// The voices of the radio lie in the app for the phone; they are taken from there.
fn clips() {
    let dir = Path::new(&env::var("CARGO_MANIFEST_DIR").unwrap()).join("../app/src/main/assets/radio");
    println!("cargo:rerun-if-changed={}", dir.display());
    let mut all: Vec<_> = std::fs::read_dir(&dir).unwrap().flatten().map(|e| e.path()).filter(|p| p.extension().is_some_and(|e| e == "ogg")).collect();
    all.sort();
    let mut text = String::from("static CLIPS: &[(&str, &[u8])] = &[\n");
    for p in &all {
        text += &format!("({:?}, include_bytes!({:?})),\n", p.file_name().unwrap().to_string_lossy(), p.canonicalize().unwrap());
    }
    text += "];\n";
    std::fs::write(Path::new(&env::var("OUT_DIR").unwrap()).join("clips.rs"), text).unwrap();
}
