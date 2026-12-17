#!/usr/bin/env python3
"""Use a local official NDK archive or download it without changing system directories."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import stat
import sys
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
VERSION = 'r30'
SHA1 = '5107f898313790e449e87eee2183d9a20602dee9'
URL = f'https://dl.google.com/android/repository/android-ndk-{VERSION}-linux.zip'


def valid_ndk(path):
    compiler = path / 'toolchains/llvm/prebuilt/linux-x86_64/bin/clang'
    try:
        with compiler.open('rb') as binary:
            return (path / 'source.properties').is_file() and binary.read(4) == b'\x7fELF' and os.access(compiler, os.X_OK)
    except OSError:
        return False


def archive_paths(source, base):
    for entry in source.infolist():
        path = base / entry.filename
        if not path.resolve().is_relative_to(base.resolve()):
            raise ValueError('Небезопасный путь внутри архива NDK')
        if stat.S_ISLNK(entry.external_attr >> 16):
            target = source.read(entry).decode('utf-8')
            if Path(target).is_absolute() or not (path.parent / target).resolve().is_relative_to(base.resolve()):
                raise ValueError('Небезопасная символическая ссылка внутри NDK')


def restore_symlinks(source, base):
    # zipfile extracts Unix symlinks as text; preserve the actual link targets.
    archive_paths(source, base)
    for entry in source.infolist():
        if stat.S_ISLNK(entry.external_attr >> 16):
            path = base / entry.filename
            target = source.read(entry).decode('utf-8')
            if path.is_symlink() and os.readlink(path) == target:
                continue
            if path.exists() or path.is_symlink():
                path.unlink()
            path.symlink_to(target)


def checksum(path):
    digest = hashlib.sha1()
    with path.open('rb') as source:
        while chunk := source.read(1024 * 1024):
            digest.update(chunk)
    return digest.hexdigest()


def download(url, archive):
    # Keep interrupted downloads for the next attempt instead of downloading 740 MB again.
    partial = archive.with_suffix('.part')
    offset = partial.stat().st_size if partial.exists() else 0
    if offset and checksum(partial) == SHA1:
        partial.replace(archive)
        return
    request = urllib.request.Request(url, headers={'Range': f'bytes={offset}-'} if offset else {})
    with urllib.request.urlopen(request, timeout=60) as response:
        resumed = offset > 0 and response.status == 206
        if resumed and not response.headers.get('Content-Range', '').startswith(f'bytes {offset}-'):
            raise OSError('server returned an unexpected download range')
        with partial.open('ab' if resumed else 'wb') as output:
            while chunk := response.read(1024 * 1024):
                output.write(chunk)
    partial.replace(archive)


def install_archive(archive, base, expected_checksum=SHA1):
    if checksum(archive) != expected_checksum:
        raise ValueError(f'Контрольная сумма NDK не совпала: {archive}; нужен полный официальный архив r30 Linux.')
    base.mkdir(parents=True, exist_ok=True)
    target = base / f'android-ndk-{VERSION}'
    if target.exists():
        with zipfile.ZipFile(archive) as source:
            restore_symlinks(source, base)
        if valid_ndk(target):
            return target
        raise ValueError(f'Неполный NDK: {target}; переименуйте каталог перед повторной установкой.')
    with tempfile.TemporaryDirectory(prefix='ndk-extract-', dir=base) as directory:
        staging = Path(directory)
        with zipfile.ZipFile(archive) as source:
            archive_paths(source, staging)
            source.extractall(staging)
            for entry in source.infolist():
                path = staging / entry.filename
                mode = (entry.external_attr >> 16) & 0o777
                if mode and path.exists() and not stat.S_ISLNK(entry.external_attr >> 16):
                    path.chmod(mode)
            restore_symlinks(source, staging)
        extracted = staging / target.name
        if not valid_ndk(extracted):
            raise ValueError('В архиве нет полного Android NDK r30 для Linux')
        if target.exists():
            if valid_ndk(target):
                return target
            raise ValueError(f'Обнаружен неполный каталог {target}; переименуйте его перед повторной установкой.')
        shutil.move(str(extracted), target)
    return target


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--archive', type=Path, default=os.environ.get('YGG_NDK_ARCHIVE'), help='Полный ZIP Android NDK r30 Linux, скачанный вручную')
    args = parser.parse_args()
    base = ROOT / '.tools'
    target = base / f'android-ndk-{VERSION}'
    if valid_ndk(target):
        print(target)
        return
    base.mkdir(exist_ok=True)
    archive = args.archive or base / f'android-ndk-{VERSION}-linux.zip'
    if args.archive and not archive.is_file():
        parser.error(f'Архив не найден: {archive}')
    if not archive.exists():
        print('Downloading official Android NDK (~740 MB)…', file=sys.stderr)
        try:
            download(URL, archive)
        except OSError as error:
            raise SystemExit(
                f'Не удалось скачать NDK: {error}\n'
                'Установите NDK через Android Studio → Tools → SDK Manager → SDK Tools → NDK (Side by side).\n'
                'Либо скачайте ZIP в браузере и задайте YGG_NDK_ARCHIVE=/полный/путь/android-ndk-r30-linux.zip.\n'
                'Если работает только браузер через прокси, настройте HTTPS_PROXY для процесса сборки.'
            ) from None
    try:
        print('Extracting NDK…', file=sys.stderr)
        print(install_archive(archive, base))
    except (OSError, ValueError, zipfile.BadZipFile) as error:
        raise SystemExit(str(error)) from None


if __name__ == '__main__':
    main()
