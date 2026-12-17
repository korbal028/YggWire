//go:build linux && !android

package vpn

import (
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
)

// Retain the original file OR symlink, not just its contents. A persistent backup
// also permits manual recovery after SIGKILL/power loss while the VPN was active.
func replaceResolver(path, dns string) (func(), error) {
	backup := filepath.Join(filepath.Dir(path), ".yggwire-resolv.conf.original")
	if _, err := os.Lstat(backup); err == nil {
		return nil, errors.New("обнаружена резервная копия resolv.conf от прерванного сеанса; восстановите DNS по README")
	}
	if _, err := os.Lstat(path); err != nil {
		return nil, err
	}
	f, err := os.CreateTemp(filepath.Dir(path), ".yggwire-dns-")
	if err != nil {
		return nil, err
	}
	temp := f.Name()
	defer os.Remove(temp)
	if err = f.Chmod(0644); err != nil {
		f.Close()
		return nil, err
	}
	_, err = f.WriteString("# YggWire active session\nnameserver " + dns + "\noptions timeout:2 attempts:2\n")
	closeErr := f.Close()
	if err != nil {
		return nil, err
	}
	if closeErr != nil {
		return nil, closeErr
	}
	if err = os.Rename(path, backup); err != nil {
		return nil, err
	}
	if err = os.Rename(temp, path); err != nil {
		_ = os.Rename(backup, path)
		return nil, err
	}
	return func() { _ = os.Rename(backup, path) }, nil
}
func manageDNS(dns string) (func(), error) {
	if tool, err := exec.LookPath("resolvectl"); err == nil && exec.Command(tool, "status").Run() == nil {
		revert := func() { _ = exec.Command(tool, "revert", "yggwire0").Run() }
		for _, args := range [][]string{{"dns", "yggwire0", dns}, {"domain", "yggwire0", "~."}, {"default-route", "yggwire0", "yes"}} {
			if out, err := exec.Command(tool, args...).CombinedOutput(); err != nil {
				revert()
				return nil, fmt.Errorf("настройка DNS: %s: %w", out, err)
			}
		}
		return revert, nil
	}
	return replaceResolver("/etc/resolv.conf", dns)
}
