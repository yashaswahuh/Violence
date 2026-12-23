# Free 24/7 server and database on Oracle Cloud

> **Online friends are on hold** and switched off in the app and the server (see
> [README.md](README.md)). Keep this guide for when they come back.

This guide puts the whole Violence backend on one Oracle Cloud **Always Free**
machine that runs day and night:

| Part | What it does |
|---|---|
| PostgreSQL | The database for online friends: profiles and friend lists. |
| Violence Jam server | Jam parties and online friends (the Go server in `backend/`). The setup switches friends on there. |
| Caddy | Gives the server an `https://` address and renews its certificate. |
| Daily backup | Saves a copy of the database every night and keeps the last 14. |

**Why not Oracle's own database service?** Oracle's free databases are Oracle,
MySQL and NoSQL databases. The server is written for PostgreSQL, so PostgreSQL
runs on the free machine instead.

**Why the server goes on the same machine:** the database can then refuse every
connection from the internet. Only the server, on the same machine, can reach it.
The server also never sleeps there. Render's free plan sleeps after 15 minutes
and includes 5 GB of traffic a month; Oracle includes 10 TB a month.

Everything here is free. You need about an hour, mostly for steps 1 and 2.

---

## Before you start

- **A card.** Oracle asks for a credit or debit card when you sign up. Oracle
  says it is not charged unless you upgrade the account. Do not upgrade.
- **A phone number** for the sign-up check.
- **Your home region.** You pick it once at sign-up, and free machines can only
  be made there. Pick the region closest to your users (for example Mumbai or
  Hyderabad for India, Singapore for South-East Asia). Busy regions sometimes run
  out of free machines; step 2 explains what to do then.
- **Windows 10 or 11.** The commands below are for PowerShell, which already
  has `ssh`, `scp` and `tar`.

---

## Step 1: Make the Oracle account

1. Go to <https://www.oracle.com/cloud/free/> and choose **Start for free**.
2. Fill in the form, choose your **home region** carefully, and finish the
   card and phone checks.
3. Wait for the email that says the account is ready (usually a few minutes),
   then sign in to the console.

## Step 2: Make the machine

1. In the console menu (☰), open **Compute → Instances → Create instance**.
2. **Name:** `violence-jam`.
3. **Image:** choose **Change image → Ubuntu → Canonical Ubuntu 24.04**. Not
   the "Minimal" one, and not 22.04: the setup script needs 24.04.
4. **Shape:** choose **Change shape → Ampere → VM.Standard.A1.Flex**, with
   **1 OCPU and 6 GB memory**. It is marked *Always Free-eligible*.
   - If Oracle says **"Out of capacity"**, try another *availability domain* on
     the same page, or try again later. Or choose **AMD →
     VM.Standard.E2.1.Micro** (also Always Free). It is small (1 GB memory) but
     enough for this server.
5. **Networking:** leave **Create new virtual cloud network** and **Create new
   public subnet** selected, and make sure **Assign a public IPv4 address** is
   on.
6. **SSH keys:** choose **Generate a key pair for me** and click **Save private
   key**. Keep this file safe: it is the only way into the machine.
7. **Boot volume:** leave it as it is.
8. Click **Create** and wait until the machine says **Running**. Write down its
   **Public IP address**.

## Step 3: Get a free name for the server

The app only talks to servers with an `https://` address, and that needs a name,
not just an IP address. DuckDNS gives names for free:

1. Go to <https://www.duckdns.org> and sign in (with GitHub or Google, for
   example).
2. Type a name, for example `violence-jam-yourname`, and click **add domain**.
3. In **current ip**, type the machine's public IP from step 2 and click
   **update ip**.

Your server's name is now `violence-jam-yourname.duckdns.org`. Below it is
written as **`YOUR-NAME.duckdns.org`**; use your own everywhere.

If you already own a domain, you can use it instead: add an **A record**
pointing to the public IP.

## Step 4: Connect to the machine from Windows

In **PowerShell**:

```powershell
# Where the key from step 2 is (change the file name to yours):
$key = "$HOME\.ssh\violence-oracle.key"
New-Item -ItemType Directory -Force "$HOME\.ssh" | Out-Null
Move-Item "$HOME\Downloads\ssh-key-*.key" $key

# ssh refuses a key that other Windows users could read:
icacls $key /inheritance:r
icacls $key /grant:r "${env:USERNAME}:(R)"

# Connect (use your machine's public IP). Type "yes" the first time.
ssh -i $key ubuntu@PUBLIC-IP
```

You are in when the prompt looks like `ubuntu@violence-jam:~$`. Type `exit` to
leave.

## Step 5: Copy the server and run the setup

In **PowerShell on your PC**, from anywhere:

```powershell
$key = "$HOME\.ssh\violence-oracle.key"
$ip  = "PUBLIC-IP"

# Pack the backend folder (without any .env file) and send it to the machine.
tar -czf "$env:TEMP\backend.tgz" --exclude=.env -C E:\Violence-clone backend
scp -i $key "$env:TEMP\backend.tgz" "ubuntu@${ip}:~/"

# Unpack it there and run the setup with your DuckDNS name.
ssh -i $key "ubuntu@$ip" "rm -rf backend && tar -xzf backend.tgz && sudo bash backend/deploy/oracle/install.sh YOUR-NAME.duckdns.org"
```

The setup takes 5 to 10 minutes. It:

- installs PostgreSQL, Caddy and Go;
- creates the database with a random password, stored only in
  `/etc/violence-jam/env` on the machine;
- builds the server and starts it, so that it starts again after a crash or a
  reboot;
- sets up HTTPS for your name;
- opens ports 80 and 443 in the machine's own firewall;
- turns on the nightly backup.

It ends with **Done.** If it stops with **ERROR:**, the line says what is wrong;
see *Problems* at the end.

The packed folder is your local copy, so this works before anything is pushed
to GitHub.

## Step 6: Open the ports in Oracle's firewall

Oracle has a second firewall in front of the machine. Open the same two ports
there:

1. Console menu (☰) → **Networking → Virtual cloud networks** → open the network
   created in step 2.
2. Open **Security Lists** (in newer consoles, the **Security** tab) → **Default
   Security List**.
3. **Add Ingress Rules**, and add two rules:

   | Source CIDR | IP Protocol | Destination Port Range |
   |---|---|---|
   | `0.0.0.0/0` | TCP | `80` |
   | `0.0.0.0/0` | TCP | `443` |

Port 80 is only used to get and renew the certificate. Do **not** open `5432`
(the database) or `8000` (the server behind Caddy): nothing outside the machine
should reach them.

## Step 7: Check that it works

1. In a browser, open `https://YOUR-NAME.duckdns.org/healthz`. It should show a
   short answer instead of an error. The first time can take a minute, while
   Caddy gets the certificate.
2. Check that the database is connected:

   ```powershell
   ssh -i $key "ubuntu@$ip" "sudo journalctl -u violence-jam -n 30 --no-pager"
   ```

   Look for **`friends: ready`**.

## Step 8: Point the app at the server

First set `FriendsOnline.AVAILABLE` to `true` in the app and build it; until then the
app shows nothing of online friends.

- **To try it now:** in the app, open **Listen together**, set the server to
  `https://YOUR-NAME.duckdns.org`, then turn on **Online friends** in Friends.
- **For everyone:** set `JAM_BACKEND_URL` to `https://YOUR-NAME.duckdns.org`
  (in `local.properties`, or as a GitHub repository variable for CI builds) and
  release an update. Apps already installed keep their old server address until
  they update.

Online friends always use the server the account was made on. Use one server
for everybody, so friends can find each other. If you used a Render server
before, stop it once the update with the new address is out.

---

## Updating the server later

Run the three commands from **step 5** again. The setup builds the new version
and restarts it. The database, its password and the settings are kept. Jam
parties that are running at that moment end; friends stay.

## Backups

Every night (around 03:30 UTC) the machine saves the database to
`/var/backups/violence/` and keeps the last 14 days. A backup holds profile
names, avatar ids, colours and who is friends with whom; no keys or passwords.

**Copy them to your PC now and then**, because they are lost if the machine is:

```powershell
New-Item -ItemType Directory -Force "$HOME\violence-backups" | Out-Null
scp -i $key "ubuntu@${ip}:/var/backups/violence/*.dump" "$HOME\violence-backups\"
```

To restore a backup onto a machine (for example a new one, after steps 2 to 7):

```powershell
# Change the file name to the backup you want.
scp -i $key "$HOME\violence-backups\violence-2026-12-05.dump" "ubuntu@${ip}:/tmp/restore.dump"
ssh -i $key "ubuntu@$ip" "sudo chmod 644 /tmp/restore.dump && sudo systemctl stop violence-jam && sudo -u postgres pg_restore --clean --if-exists --no-owner --role=violence -d violence /tmp/restore.dump; sudo systemctl start violence-jam; rm -f /tmp/restore.dump"
```

## Keeping it free and running

- **Only use resources marked *Always Free-eligible*.** Do not upgrade the
  account. Oracle says the card is only charged after an upgrade.
- **Oracle may reclaim idle free machines.** Oracle's rule: a free machine may
  be reclaimed if, over 7 days, its CPU (95th percentile), network and memory
  (Ampere only) all stay under 20%. A quiet server can fall under that. Oracle's
  page does not say whether upgrading changes this. Your safety net is the
  backups: copy them to your PC regularly, and if the machine is ever reclaimed,
  repeat steps 2 to 7 and restore the latest backup. Do not run fake load to get
  around the rule.
- **Updates:** Ubuntu installs security updates by itself. Restart the machine
  about once a month with `ssh -i $key "ubuntu@$ip" "sudo reboot"`. Everything
  starts again by itself.
- **The database password** is only in `/etc/violence-jam/env` on the machine.
  You never need to type or copy it. Do not paste it anywhere.
- **The SSH key** from step 2 opens the machine. Do not share it or commit it.

## Problems

| What you see | What to do |
|---|---|
| `UNPROTECTED PRIVATE KEY FILE` when connecting | Run the two `icacls` lines from step 4 again. |
| `Out of capacity` when creating the machine | Try another availability domain, try later, or use VM.Standard.E2.1.Micro (step 2). |
| `ERROR: Use the Ubuntu 24.04 image` | Make the machine again with Canonical Ubuntu 24.04. |
| The browser cannot open `https://YOUR-NAME.duckdns.org` | Check step 6, and that DuckDNS shows the machine's current IP. Then: `ssh -i $key "ubuntu@$ip" "sudo journalctl -u caddy -n 50 --no-pager"` |
| Certificate error in the browser | Wait a few minutes. Caddy needs port 80 open (step 6) to get the certificate. |
| `friends: database not ready` in the log | `ssh -i $key "ubuntu@$ip" "sudo systemctl status postgresql --no-pager"` |
| The app says the server does not offer online friends | The app is pointed at a different server: check step 8. |
| The machine's public IP changed | Put the new IP in DuckDNS (step 3). |

## What the setup leaves where

| Path on the machine | What |
|---|---|
| `/opt/violence-jam/server` | The server program. |
| `/etc/violence-jam/env` | Settings and the database address with its password (readable only by root and the server). |
| `/etc/systemd/system/violence-jam.service` | Starts the server at boot and after a crash. |
| `/etc/caddy/Caddyfile` | HTTPS for your name, passed on to the server. |
| `/var/backups/violence/` | Nightly database backups. |
| `backend/deploy/oracle/` (in this repo) | The setup script and these service files. |
