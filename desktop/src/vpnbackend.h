#pragma once

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QTemporaryDir>
#include <memory>

// Keep the privileged helper outside the user's AppImage FUSE mount: root
// cannot access that mount. The ordinary RPC backend stays inside the image.
class VpnBackend {
  std::unique_ptr<QTemporaryDir> directory;

public:
  QString prepare(const QString &backend, QString *error) {
    error->clear();
    const auto appdir = QFileInfo(qEnvironmentVariable("APPDIR")).canonicalFilePath();
    const auto source = QFileInfo(backend).canonicalFilePath();
    if (appdir.isEmpty() || !source.startsWith(appdir + '/'))
      return backend;
    if (directory)
      return directory->filePath("yggwire-core");

    auto temp = std::make_unique<QTemporaryDir>(
        QDir::temp().filePath("yggwire-vpn-XXXXXX"));
    if (!temp->isValid()) {
      *error = "Не удалось создать временный каталог для VPN-ядра.";
      return {};
    }
    const auto target = temp->filePath("yggwire-core");
    QFile helper(source);
    if (!helper.copy(target)) {
      *error = "Не удалось подготовить VPN-ядро вне AppImage: " + helper.errorString();
      return {};
    }
    QFile staged(target);
    if (!staged.setPermissions(QFile::ReadOwner | QFile::ExeOwner)) {
      *error = "Не удалось установить права VPN-ядра: " + staged.errorString();
      return {};
    }
    directory = std::move(temp);
    return target;
  }
};
