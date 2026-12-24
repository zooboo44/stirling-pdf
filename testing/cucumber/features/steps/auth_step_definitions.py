"""Requests with and without credentials, and assertions on their JSON responses."""

import requests
from behave import then, when

from api_base import API_HEADERS, BASE_URL


@when('I send a {method:w} request to "{endpoint}" while signed in')
def step_request_signed_in(context, method, endpoint):
    context.response = requests.request(
        method, f"{BASE_URL}{endpoint}", headers=API_HEADERS, timeout=60
    )


@when('I send a {method:w} request to "{endpoint}" with no authentication')
def step_request_anonymous(context, method, endpoint):
    context.response = requests.request(method, f"{BASE_URL}{endpoint}", timeout=60)


@then('the response status code should be one of "{codes}"')
def step_status_code_one_of(context, codes):
    """Assert that the response status code matches any one of a comma-separated list."""
    allowed = [int(c.strip()) for c in codes.split(",")]
    actual = context.response.status_code
    assert actual in allowed, (
        f"Expected status code to be one of {allowed} but got {actual}. "
        f"Body: {context.response.text[:500]}"
    )


@then('the response JSON field "{field}" should equal "{expected}"')
def step_json_top_field_equals(context, field, expected):
    """Assert a top-level JSON field equals the expected string value.

    JSON booleans (true/false) are compared as lowercase strings to match
    JSON serialisation ("true"/"false"), not Python's "True"/"False".
    """
    data = context.response.json()
    value = data.get(field, "")
    actual = str(value).lower() if isinstance(value, bool) else str(value)
    assert actual == expected, (
        f"Expected JSON field '{field}' == '{expected}' but got '{actual}'. "
        f"Full response: {data}"
    )


@then('the response JSON error should contain "{error_text}"')
def step_json_error_contains(context, error_text):
    """Assert the error/message/detail field contains the expected substring (case-insensitive)."""
    data = context.response.json()
    error = (
        data.get("error")
        or data.get("message")
        or data.get("detail")
        or ""
    )
    assert error_text.lower() in str(error).lower(), (
        f"Expected '{error_text}' (case-insensitive) in error response but got: '{error}'. "
        f"Full response: {data}"
    )


@then('the response JSON field "{field}" should not be empty')
def step_json_top_field_not_empty(context, field):
    """Assert a top-level JSON field is present and non-empty."""
    data = context.response.json()
    value = data.get(field)
    assert value is not None and str(value) != "", (
        f"Expected field '{field}' to be non-empty, got: {value!r}. "
        f"Full response: {data}"
    )


@then("the response body should not be empty")
def step_response_body_not_empty(context):
    """Assert that the raw response body contains at least one byte."""
    assert len(context.response.content) > 0, "Response body is empty"


@then("the response JSON should be a list")
def step_response_is_list(context):
    """Assert that the top-level response JSON value is a list."""
    data = context.response.json()
    assert isinstance(data, list), (
        f"Expected response to be a JSON list but got: {type(data).__name__}. "
        f"Content: {str(data)[:200]}"
    )


@then('the response JSON field "{field}" should be a list')
def step_json_field_is_list(context, field):
    """Assert a top-level JSON field is a list."""
    data = context.response.json()
    value = data.get(field)
    assert isinstance(value, list), (
        f"Expected field '{field}' to be a list but got: {type(value).__name__}. "
        f"Full response: {data}"
    )


@then('the response JSON field "{field}" should be true')
def step_json_field_is_true(context, field):
    """Assert a top-level JSON boolean field is true."""
    data = context.response.json()
    value = data.get(field)
    actual = str(value).lower() if isinstance(value, bool) else str(value).lower()
    assert actual == "true", (
        f"Expected field '{field}' to be true but got: {value!r}. "
        f"Full response: {data}"
    )


@then('the response JSON field "{field}" should be false')
def step_json_field_is_false(context, field):
    """Assert a top-level JSON boolean field is false."""
    data = context.response.json()
    value = data.get(field)
    actual = str(value).lower() if isinstance(value, bool) else str(value).lower()
    assert actual == "false", (
        f"Expected field '{field}' to be false but got: {value!r}. "
        f"Full response: {data}"
    )
