# Step 8: Deployment

_Started 2026-12-18. The packaging is done and tested on the laptop. The Azure server is next._

Main: a virtual machine on Azure for Students. Backup for demo day: the same set on the laptop.

## How it fits together

```
phone --HTTPS--> web (Caddy) --/api--> backend --> cv-service
                  | app files             |
                  | certificate           '------> postgres
```

| File | What it does |
|---|---|
| `backend/Dockerfile`, `cv-service/Dockerfile`, `frontend/Dockerfile` | How each part is packaged. Build tools stay out of the final images |
| `deploy/docker-compose.yml` | Runs the four parts together, in the right order, restarting them after a crash or reboot |
| `deploy/Caddyfile` | HTTPS certificate, app files, forwarding `/api`, security headers |
| `deploy/setup-server.sh` | First-time setup of the server: Docker, random passwords, nightly backup, start |
| `deploy/backup.sh`, `deploy/restore.sh` | Save and put back the database and the signing key |

- **Only Caddy can be reached from the internet.** The database and the photo
  analysis are on an internal network with no way in or out.
- **Nothing secret is in the images or in Git.** The server makes its own random
  passwords in `.env`.
- **Data lives in Docker volumes**, so updating or rebuilding keeps it.
  `docker compose down` keeps it too; adding `-v` **deletes** it.
- The whole set uses about 400 MB of memory when idle. 4 GB leaves room for building.

## Part 1: Create the server (Azure portal)

1. https://portal.azure.com > **Virtual machines** > **Create** > Virtual machine.
2. Basics:
   - Resource group: new, `fdl`. Name: `fdl-server`.
   - Region: the nearest one your student account allows (try Central India first).
   - Image: **Ubuntu Server 24.04 LTS, x64**.
   - Size: **2 vCPU, 4 GB memory** (B-series, e.g. B2s). Check the monthly price shown.
   - Authentication: **SSH public key**, username `azureuser`, generate a new key pair.
   - Inbound ports: allow **SSH (22), HTTP (80), HTTPS (443)**.
3. Create, and **download the private key** (`fdl-server_key.pem`). It is shown once.
   Keep it in `C:\Users\<you>\.ssh\`, never in the repo.
4. Open the VM's **public IP address** resource and check the assignment is **Static**.
5. **Cost Management > Budgets**: add a budget with an email alert at 50% and 80%.

## Part 2: The web address (DuckDNS)

1. https://www.duckdns.org > log in > add a name.
2. Put the server's public IP in its "current ip" box > **update ip**.

## Part 3: Install

```powershell
ssh -i $HOME\.ssh\fdl-server_key.pem azureuser@<server-ip>
```

Then, on the server:

```bash
git clone https://github.com/sanvigowda/field_drug-logger.git
cd field_drug-logger
sudo bash deploy/setup-server.sh <name>.duckdns.org
sudo grep ADMIN_PASSWORD .env
```

Open `https://<name>.duckdns.org`, log in, and change the admin password under My account.

## Running it

All on the server, in `~/field_drug-logger`.

| To do | Command |
|---|---|
| Update to the newest code | `git pull && sudo docker compose --env-file .env -f deploy/docker-compose.yml up -d --build --wait` |
| See what is running | `sudo docker compose --env-file .env -f deploy/docker-compose.yml ps` |
| Read a part's messages | `sudo docker compose --env-file .env -f deploy/docker-compose.yml logs --tail 50 backend` |
| Back up now | `sudo bash deploy/backup.sh` |
| Restore | `sudo bash deploy/restore.sh <db file> <keys file>` |

**Copy the backups to the laptop.** They are made at 02:30 UTC (08:00 IST) and
kept 14 days, but on the same server. In PowerShell (through `cmd`, because
PowerShell 5 damages binary output):

```powershell
cmd /c "ssh -i %USERPROFILE%\.ssh\fdl-server_key.pem azureuser@<server-ip> sudo tar -C /var/backups -cf - fdl > fdl-backup.tar"
```

That file holds the private signing key and all photos: don't share or commit it.

## Backup for demo day: the laptop

The same set runs on the laptop, with Tailscale Funnel giving it a public HTTPS
address. Set `SITE_ADDRESS=:80` in the laptop's `.env` (the tunnel does the
HTTPS), start the set, then `tailscale funnel 80`. It has its own records and
its own key. To be set up and rehearsed before the demo.

## How it was checked (on the laptop, 2026-12-18)

- Built from nothing in 1 min 46 s; all four parts healthy.
- All browser checks on the packaged set: new test 6/6, history 22/22, admin
  28/28, offline 21/21 (with the web part stopped, the app still opens).
- Backup, delete everything, start empty, restore: same records, same key, the
  chain verifies, and new tests continue it. The app's database login still
  can't change records.
- The analysis service can't reach the internet. HTTP redirects to HTTPS.
- Once, building hung for minutes on a download. Downloads now give up after 20 s and retry.

Not tested yet: the server itself, a real certificate, a real phone, Tailscale.
