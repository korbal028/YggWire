#include "vpnbackend.h"
#include <QCoreApplication>
#include <QProcess>
#include <sys/stat.h>

static void check(bool ok, const char *message) {
  if (!ok)
    qFatal("%s", message);
}

int main(int argc, char **argv) {
  QCoreApplication app(argc, argv);
  QTemporaryDir image(QDir::temp().filePath(".mount_YggWire-test-XXXXXX"));
  check(image.isValid(), "create simulated AppImage mount");
  QDir root(image.path());
  check(root.mkpath("usr/libexec"), "create libexec");
  const auto source = root.filePath("usr/libexec/yggwire-core");
  QFile helper(source);
  check(helper.open(QIODevice::WriteOnly), "create helper");
  const QByteArray script = "#!/bin/sh\nread request\nprintf '%s:%s\\n' \"$1\" \"$request\"\n";
  check(helper.write(script) == script.size(), "write helper");
  helper.close();
  check(helper.setPermissions(QFile::ReadOwner | QFile::ExeOwner), "helper permissions");
  QString error;

  // Installed binaries (including Nix's polkit policy path) must keep their path.
  qunsetenv("APPDIR");
  VpnBackend installed;
  check(installed.prepare(source, &error) == source && error.isEmpty(),
        "installed backend path unchanged");
  qputenv("APPDIR", (image.path() + "-other").toUtf8());
  check(installed.prepare(source, &error) == source, "ignore unrelated APPDIR");

  qputenv("APPDIR", image.path().toUtf8());
  QString staged;
  {
    VpnBackend backend;
    staged = backend.prepare(source, &error);
    check(!staged.isEmpty() && error.isEmpty(), "stage AppImage helper");
    check(!staged.startsWith(image.path() + '/'), "helper outside FUSE mount");
    struct stat status {};
    check(::stat(qPrintable(staged), &status) == 0 && (status.st_mode & 0777) == 0500,
          "helper accessible only to owner");
    const auto directory = QFileInfo(staged).absolutePath();
    check(::stat(qPrintable(directory), &status) == 0 && (status.st_mode & 0777) == 0700,
          "private temporary directory");
    check(backend.prepare(source, &error) == staged, "reuse helper on reconnect");
    // Hide the original tree after staging; stdin/stdout RPC must still work.
    check(root.rename("usr", "hidden"), "hide original helper");
    QProcess process;
    process.start(staged, {"--vpn"});
    check(process.waitForStarted(), "start staged helper without original mount");
    process.write("request\n");
    process.closeWriteChannel();
    check(process.waitForFinished() && process.exitCode() == 0 &&
              process.readAllStandardOutput() == "--vpn:request\n",
          "staged helper arguments and RPC");
  }
  check(!QFileInfo::exists(QFileInfo(staged).absolutePath()), "clean up helper directory");
  check(root.rename("hidden", "usr"), "restore original helper");

  // Fail before pkexec when copying fails, and allow a later retry.
  const auto savedTmp = qgetenv("TMPDIR");
  qputenv("TMPDIR", root.filePath("missing/tmp").toUtf8());
  VpnBackend retry;
  check(retry.prepare(source, &error).isEmpty() && !error.isEmpty(),
        "report staging failure");
  if (savedTmp.isNull())
    qunsetenv("TMPDIR");
  else
    qputenv("TMPDIR", savedTmp);
  check(!retry.prepare(source, &error).isEmpty() && error.isEmpty(), "retry staging");
  return 0;
}
