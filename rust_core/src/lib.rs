//! Ferrox Core — Native Rust JNI Engine for Android
//!
//! Built automatically in the cloud via `.github/workflows/build-rust-apk.yml`
//! (or locally with `cargo ndk -t arm64-v8a -t armeabi-v7a -o ../app/src/main/jniLibs build --release`).

use crc32fast::Hasher as Crc32Hasher;
use flate2::read::GzDecoder;
use flate2::write::GzEncoder;
use flate2::Compression;
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use md5::Md5;
use sha2::{Digest, Sha256};
use std::fs::{self, File};
use std::io::{self, Read};
use std::path::{Component, Path, PathBuf};
use walkdir::WalkDir;

const IO_BUF_SIZE: usize = 64 * 1024;

/// Strictly sanitizes archive entry paths against Zip-Slip / path traversal attacks.
pub fn safe_join(dest_root: &Path, entry_path: &str) -> io::Result<PathBuf> {
    let mut normalized = PathBuf::new();
    for component in Path::new(entry_path).components() {
        match component {
            Component::Normal(part) => normalized.push(part),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                return Err(io::Error::new(
                    io::ErrorKind::PermissionDenied,
                    format!("Blocked unsafe archive entry path: {entry_path}"),
                ));
            }
        }
    }
    Ok(dest_root.join(normalized))
}

pub fn compute_sha256(path: &Path) -> io::Result<String> {
    let mut file = File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0u8; IO_BUF_SIZE];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    let digest = hasher.finalize();
    Ok(digest.iter().map(|b| format!("{b:02x}")).collect())
}

pub fn compute_md5(path: &Path) -> io::Result<String> {
    let mut file = File::open(path)?;
    let mut hasher = Md5::new();
    let mut buf = vec![0u8; IO_BUF_SIZE];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    let digest = hasher.finalize();
    Ok(digest.iter().map(|b| format!("{b:02x}")).collect())
}

pub fn compute_crc32(path: &Path) -> io::Result<String> {
    let mut file = File::open(path)?;
    let mut hasher = Crc32Hasher::new();
    let mut buf = vec![0u8; IO_BUF_SIZE];
    loop {
        let n = file.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(format!("{:08X}", hasher.finalize()))
}

pub fn create_tar_gz(source_path: &Path, output_archive: &Path) -> io::Result<()> {
    let out_file = File::create(output_archive)?;
    let gz = GzEncoder::new(out_file, Compression::default());
    let mut builder = tar::Builder::new(gz);

    let root_name = source_path
        .file_name()
        .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "Invalid source path"))?;

    if source_path.is_dir() {
        for entry in WalkDir::new(source_path).into_iter().filter_map(Result::ok) {
            let path = entry.path();
            let rel = path.strip_prefix(source_path).unwrap_or(path);
            let archive_path = Path::new(root_name).join(rel);
            if path.is_dir() {
                builder.append_dir(&archive_path, path)?;
            } else if path.is_file() {
                builder.append_path_with_name(path, &archive_path)?;
            }
        }
    } else {
        builder.append_path_with_name(source_path, root_name)?;
    }

    let gz = builder.into_inner()?;
    gz.finish()?;
    Ok(())
}

pub fn extract_tar_gz(archive_path: &Path, dest_dir: &Path) -> io::Result<i32> {
    fs::create_dir_all(dest_dir)?;
    let file = File::open(archive_path)?;
    let gz = GzDecoder::new(file);
    let mut archive = tar::Archive::new(gz);
    let mut count = 0i32;

    for entry_res in archive.entries()? {
        let mut entry = entry_res?;
        let raw_path = entry.path()?.to_string_lossy().into_owned();
        let target = safe_join(dest_dir, &raw_path)?;
        if entry.header().entry_type().is_dir() {
            fs::create_dir_all(&target)?;
        } else {
            if let Some(parent) = target.parent() {
                fs::create_dir_all(parent)?;
            }
            let mut out = File::create(&target)?;
            io::copy(&mut entry, &mut out)?;
        }
        count += 1;
    }
    Ok(count)
}

pub fn extract_zip(archive_path: &Path, dest_dir: &Path) -> io::Result<i32> {
    fs::create_dir_all(dest_dir)?;
    let file = File::open(archive_path)?;
    let mut archive = zip::ZipArchive::new(file)
        .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, e.to_string()))?;
    let mut count = 0i32;

    for i in 0..archive.len() {
        let mut entry = archive
            .by_index(i)
            .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, e.to_string()))?;
        let target = safe_join(dest_dir, entry.name())?;
        if entry.is_dir() {
            fs::create_dir_all(&target)?;
        } else {
            if let Some(parent) = target.parent() {
                fs::create_dir_all(parent)?;
            }
            let mut out = File::create(&target)?;
            io::copy(&mut entry, &mut out)?;
        }
        count += 1;
    }
    Ok(count)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let version = format!("ferrox_core {} (Rust Native JNI)", env!("CARGO_PKG_VERSION"));
    env.new_string(version)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeSha256(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let path_str: String = match env.get_string(&path) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    let result = compute_sha256(Path::new(&path_str)).unwrap_or_default();
    env.new_string(result)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeMd5(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let path_str: String = match env.get_string(&path) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    let result = compute_md5(Path::new(&path_str)).unwrap_or_default();
    env.new_string(result)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeCrc32(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jstring {
    let path_str: String = match env.get_string(&path) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    let result = compute_crc32(Path::new(&path_str)).unwrap_or_default();
    env.new_string(result)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeCreateTarGz(
    mut env: JNIEnv,
    _class: JClass,
    source_path: JString,
    output_path: JString,
) -> jboolean {
    let src: String = match env.get_string(&source_path) {
        Ok(s) => s.into(),
        Err(_) => return JNI_FALSE,
    };
    let dst: String = match env.get_string(&output_path) {
        Ok(s) => s.into(),
        Err(_) => return JNI_FALSE,
    };
    match create_tar_gz(Path::new(&src), Path::new(&dst)) {
        Ok(()) => JNI_TRUE,
        Err(_) => JNI_FALSE,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeExtractTarGz(
    mut env: JNIEnv,
    _class: JClass,
    archive_path: JString,
    dest_dir: JString,
) -> jint {
    let arc: String = match env.get_string(&archive_path) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    let dst: String = match env.get_string(&dest_dir) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    extract_tar_gz(Path::new(&arc), Path::new(&dst)).unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeExtractZip(
    mut env: JNIEnv,
    _class: JClass,
    archive_path: JString,
    dest_dir: JString,
) -> jint {
    let arc: String = match env.get_string(&archive_path) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    let dst: String = match env.get_string(&dest_dir) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    extract_zip(Path::new(&arc), Path::new(&dst)).unwrap_or(-1)
}
