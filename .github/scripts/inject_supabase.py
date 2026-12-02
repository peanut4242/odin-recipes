"""Insert the community server URL + public key into lucid/index.html at build time.

The values come from GitHub repository secrets (SUPABASE_URL, SUPABASE_KEY), so they are
never stored in the source code. If they are not set, the placeholders stay and all
community features remain hidden in the app.
"""
import base64, json, os, re, sys

url = os.environ.get("SUPABASE_URL", "").strip()
key = os.environ.get("SUPABASE_KEY", "").strip()

if not url or not key:
    print("No community secrets set: community features stay hidden in this build.")
    sys.exit(0)

# Safety: refuse to ship a SECRET key inside an app.
if key.startswith("sb_secret_"):
    sys.exit("ERROR: SUPABASE_KEY is a SECRET key. Use the publishable (or anon) key instead.")
if key.count(".") == 2:  # legacy JWT-style key: check its role
    try:
        payload = key.split(".")[1]
        payload += "=" * (-len(payload) % 4)
        role = json.loads(base64.urlsafe_b64decode(payload)).get("role")
    except Exception:
        role = None
    if role == "service_role":
        sys.exit("ERROR: SUPABASE_KEY is the service_role key. Use the anon (public) key instead.")

if not re.fullmatch(r"https://[a-z0-9-]+\.supabase\.co", url):
    sys.exit("ERROR: SUPABASE_URL must look like https://xxxxxxxx.supabase.co")

path = "lucid/index.html"
html = open(path, encoding="utf-8").read()
if "__SUPABASE_URL__" not in html or "__SUPABASE_KEY__" not in html:
    sys.exit("ERROR: placeholders not found in " + path)
html = html.replace("__SUPABASE_URL__", url).replace("__SUPABASE_KEY__", key)
open(path, "w", encoding="utf-8").write(html)
print("Community settings inserted into this build.")
