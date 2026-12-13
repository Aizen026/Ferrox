//! Ferrox Core — Multi-Threaded Native Rust JNI Engine for Android
//!
//! Offloads hashing (SHA-256, MD5, CRC32), parallel recursive search & directory
//! sizing (via `rayon`), ZIP / TAR.GZ / ZSTD compression and extraction with strict
//! Zip-Slip sanitization.

use crc32fast::Hasher as Crc32Hasher;
use flate2::read::GzDecoder;
use flate2::write::GzEncoder;
use flate2::Compression;
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use md5::Md5;
use rayon::prelude::*;
use sha2::{Digest, Sha256};
use std::fs::{self, File};
use std::io::{self, Read, Write};
use std::path::{Component, Path, PathBuf};
use walkdir::WalkDir;
use zip::write::SimpleFileOptions;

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

/// Multi-threaded directory size calculation using `walkdir` + `rayon`.
pub fn fast_dir_size(root: &Path) -> u64 {
    let paths: Vec<PathBuf> = WalkDir::new(root)
        .into_iter()
        .filter_map(Result::ok)
        .map(|e| e.into_path())
        .collect();

    paths
        .par_iter()
        .filter_map(|p| fs::metadata(p).ok())
        .filter(|m| m.is_file())
        .map(|m| m.len())
        .sum()
}

/// Parallel recursive filename search returning up to `limit` paths separated by newlines.
pub fn fast_search(root: &Path, query_lower: &str, include_hidden: bool, limit: usize) -> String {
    let entries: Vec<PathBuf> = WalkDir::new(root)
        .max_depth(8)
        .into_iter()
        .filter_map(Result::ok)
        .map(|e| e.into_path())
        .collect();

    let mut matches: Vec<String> = entries
        .par_iter()
        .filter(|p| {
            let name = match p.file_name().and_then(|s| s.to_str()) {
                Some(n) => n,
                None => return false,
            };
            if !include_hidden && name.starts_with('.') {
                return false;
            }
            query_lower.is_empty() || name.to_lowercase().contains(query_lower)
        })
        .filter_map(|p| p.to_str().map(String::from))
        .collect();

    matches.truncate(limit);
    matches.join("\n")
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

pub fn create_zip(source_path: &Path, output_archive: &Path) -> io::Result<()> {
    let out_file = File::create(output_archive)?;
    let mut zip = zip::ZipWriter::new(out_file);
    let options = SimpleFileOptions::default().compression_method(zip::CompressionMethod::Deflated);
    let root_name = source_path
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("archive");

    if source_path.is_dir() {
        for entry in WalkDir::new(source_path).into_iter().filter_map(Result::ok) {
            let path = entry.path();
            let rel = path.strip_prefix(source_path).unwrap_or(path);
            let archive_path = Path::new(root_name).join(rel);
            let path_str = archive_path.to_string_lossy().replace('\\', "/");
            if path.is_dir() {
                let _ = zip.add_directory(format!("{path_str}/"), options);
            } else if path.is_file() {
                zip.start_file(path_str, options)
                    .map_err(|e| io::Error::new(io::ErrorKind::Other, e.to_string()))?;
                let mut f = File::open(path)?;
                io::copy(&mut f, &mut zip)?;
            }
        }
    } else {
        zip.start_file(root_name, options)
            .map_err(|e| io::Error::new(io::ErrorKind::Other, e.to_string()))?;
        let mut f = File::open(source_path)?;
        io::copy(&mut f, &mut zip)?;
    }
    zip.finish()
        .map_err(|e| io::Error::new(io::ErrorKind::Other, e.to_string()))?;
    Ok(())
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

pub fn create_zst(source_path: &Path, output_path: &Path, level: i32) -> io::Result<()> {
    let mut src = File::open(source_path)?;
    let dst = File::create(output_path)?;
    let mut encoder = zstd::stream::Encoder::new(dst, level)?;
    io::copy(&mut src, &mut encoder)?;
    let mut inner = encoder.finish()?;
    inner.flush()?;
    Ok(())
}

pub fn extract_zst(archive_path: &Path, output_path: &Path) -> io::Result<()> {
    let src = File::open(archive_path)?;
    let mut decoder = zstd::stream::Decoder::new(src)?;
    if let Some(parent) = output_path.parent() {
        fs::create_dir_all(parent)?;
    }
    let mut dst = File::create(output_path)?;
    io::copy(&mut decoder, &mut dst)?;
    Ok(())
}

// --- JNI Exports ---

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let version = format!("ferrox_core {} (Rust Rayon + Zstd JNI)", env!("CARGO_PKG_VERSION"));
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
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeFastDirSize(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jlong {
    let path_str: String = match env.get_string(&path) {
        Ok(s) => s.into(),
        Err(_) => return -1,
    };
    fast_dir_size(Path::new(&path_str)) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeFastSearch(
    mut env: JNIEnv,
    _class: JClass,
    root_path: JString,
    query: JString,
    include_hidden: jboolean,
    limit: jint,
) -> jstring {
    let root: String = match env.get_string(&root_path) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    let q: String = match env.get_string(&query) {
        Ok(s) => s.into(),
        Err(_) => return std::ptr::null_mut(),
    };
    let res = fast_search(
        Path::new(&root),
        &q.to_lowercase(),
        include_hidden == JNI_TRUE,
        limit.max(1) as usize,
    );
    env.new_string(res)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeCreateZip(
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
    if create_zip(Path::new(&src), Path::new(&dst)).is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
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
    if create_tar_gz(Path::new(&src), Path::new(&dst)).is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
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

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeCreateZst(
    mut env: JNIEnv,
    _class: JClass,
    source_path: JString,
    output_path: JString,
    level: jint,
) -> jboolean {
    let src: String = match env.get_string(&source_path) {
        Ok(s) => s.into(),
        Err(_) => return JNI_FALSE,
    };
    let dst: String = match env.get_string(&output_path) {
        Ok(s) => s.into(),
        Err(_) => return JNI_FALSE,
    };
    if create_zst(Path::new(&src), Path::new(&dst), level).is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_engine_RustEngineBridge_nativeExtractZst(
    mut env: JNIEnv,
    _class: JClass,
    archive_path: JString,
    output_path: JString,
) -> jboolean {
    let arc: String = match env.get_string(&archive_path) {
        Ok(s) => s.into(),
        Err(_) => return JNI_FALSE,
    };
    let dst: String = match env.get_string(&output_path) {
        Ok(s) => s.into(),
        Err(_) => return JNI_FALSE,
    };
    if extract_zst(Path::new(&arc), Path::new(&dst)).is_ok() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
