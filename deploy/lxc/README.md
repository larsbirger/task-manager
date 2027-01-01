# Task Manager LXC Image (`distrobuilder`)

Self-contained [`distrobuilder`](https://linuxcontainers.org/distrobuilder/) definition for an **Ubuntu 26.04 LTS (`resolute`)** LXC container preconfigured with Podman 5+ and a first-boot bootstrap service.

On first boot, `task-manager-bootstrap.service` automatically:

1. Waits for the network (`network-online.target`).
2. Clones `https://github.com/larsbirger/task-manager.git` (`main`) into `/usr/local/src/task-manager`.
3. Uses the committed `app.jar` (or builds it from source with `docker.io/library/maven:3.9-eclipse-temurin-25` in Podman if missing).
4. Runs `deploy/setup.sh`, which installs `/opt/task-manager/app.jar`, installs the Podman Quadlet units in `/etc/containers/systemd/`, generates a fresh PostgreSQL password in `/etc/task-manager/env`, reloads systemd, and starts `task-manager-pod.service` on port `8080`.

On subsequent reboots, `task-manager-bootstrap.service` is skipped and systemd starts `task-manager-pod.service` directly via the installed Quadlet units.

## Build the LXC Image

From the repository root (or any directory):

```bash
# Build LXC tarball (meta.tar.xz + rootfs.tar.xz) — for LXC / Proxmox
sudo distrobuilder build-lxc deploy/lxc/task-manager.yaml ./build/lxc

# Or build a unified Incus image
sudo distrobuilder build-incus deploy/lxc/task-manager.yaml ./build/incus
```

Validate the YAML without building:

```bash
sudo distrobuilder validate deploy/lxc/task-manager.yaml
```

## Run the Container (LXC)

Podman inside LXC requires container **nesting** enabled on the host (Ubuntu's `/etc/lxc/default.conf` enables `lxc.apparmor.allow_nesting = 1` by default).

```bash
# 1. Create the container from the built tarballs
sudo lxc-create -n task-manager -t local -- \
  -m ./build/lxc/meta.tar.xz \
  -f ./build/lxc/rootfs.tar.xz

# 2. Start it
sudo lxc-start -n task-manager

# 3. Check its IP address
sudo lxc-ls -f

# 4. Watch first-boot setup (git clone + deploy/setup.sh + pod startup)
sudo lxc-attach -n task-manager -- journalctl -u task-manager-bootstrap.service -f
```

Once bootstrap finishes, open `http://<CONTAINER_IP>:8080`.

- **Proxmox**: copy `rootfs.tar.xz` to `/var/lib/vz/template/cache/task-manager-ubuntu-26.04.tar.xz` and create an unprivileged CT with `nesting=1` (e.g. `pct create <vmid> local:vztmpl/task-manager-ubuntu-26.04.tar.xz --features nesting=1,keyctl=1 ...`), then start it.

## Monitoring & Updating

Inside the running container:

```bash
# Follow first-boot setup
journalctl -u task-manager-bootstrap.service -f

# Follow Spring Boot & PostgreSQL logs
journalctl -u task-manager-spring.service -u task-manager-postgres.service -f

# Check pod & container services
systemctl status task-manager-pod.service task-manager-postgres.service task-manager-spring.service

# Pull latest changes from git and redeploy
sudo /usr/local/sbin/task-manager-bootstrap
```

To point at a different repository URL, branch, or fixed database password, edit `/etc/default/task-manager-bootstrap`.
