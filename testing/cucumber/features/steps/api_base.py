import os

import requests

# Server under test: the one place the default host and port live.
BASE_URL = os.environ.get("BASE_URL", "http://localhost:8080").rstrip("/")

# The administrator the server under test creates from security.initialLogin.
ADMIN_USERNAME = os.environ.get("TEST_ADMIN_USERNAME", "admin")
ADMIN_PASSWORD = os.environ.get("TEST_ADMIN_PASSWORD", "cucumber-test-password")

# Shared and filled in place by sign_in(), so modules may import it before the run starts.
API_HEADERS = {}


def sign_in():
    """Fill API_HEADERS with a new API key. Return its id, or None if the server has no sign-in."""
    accounts = f"{BASE_URL}/api/v1/accounts"
    session = requests.Session()
    status = session.get(f"{accounts}/status", timeout=30)
    if status.status_code == 404:
        return None
    status.raise_for_status()

    _post(
        session,
        f"{accounts}/session",
        {"username": ADMIN_USERNAME, "password": ADMIN_PASSWORD},
    )
    key = _post(session, f"{accounts}/me/keys", {"label": "integration tests"})
    API_HEADERS["X-API-KEY"] = key["key"]
    return key["id"]


def sign_out(key_id):
    """Revoke the key sign_in() made, with the key itself."""
    if key_id:
        requests.delete(
            f"{BASE_URL}/api/v1/accounts/me/keys/{key_id}",
            headers=API_HEADERS,
            timeout=30,
        )


def _post(session, url, body):
    # The server sets a new token when a session starts, so read it before every request.
    headers = {"X-XSRF-TOKEN": session.cookies.get("XSRF-TOKEN", "")}
    response = session.post(url, json=body, headers=headers, timeout=30)
    response.raise_for_status()
    return response.json()
