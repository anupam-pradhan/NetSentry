#!/usr/bin/env python3
"""Create and activate NetSentry's Play products: one lifetime purchase and two subscriptions with free trials.

Prices are set in USD and converted to every Play region with pricing:convertRegionPrices.
Needs a bundle with the BILLING permission uploaded first (a draft on the internal track is enough).

    python3 tools/play/play_products.py [package] [service account json]
"""
import pathlib
import sys
from decimal import Decimal

import requests
from google.auth.transport.requests import Request
from google.oauth2 import service_account

API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications"
DEFAULT_PACKAGE = "com.netsentryfirewall.app"
DEFAULT_KEY = pathlib.Path.home() / ".config" / "quietly" / "play-service-account.json"
REGIONS_VERSION = "2022/02"
OPTION_ID = "buy"
TRIAL_OFFER = "freetrial"
BENEFITS = ["Lockdown and custom blocklists", "WireGuard and Tor per app", "World map and full history", "No ads"]
DESCRIPTION = "Every NetSentry feature, and no ads."

# (product id, title, price in USD)
LIFETIME = ("netsentry_pro_lifetime", "NetSentry Pro (lifetime)", "39.99")
# (product id, base plan id, title, billing period, price in USD, free trial)
SUBSCRIPTIONS = (
    ("netsentry_pro_yearly", "yearly", "NetSentry Pro (yearly)", "P1Y", "14.99", "P14D"),
    ("netsentry_pro_monthly", "monthly", "NetSentry Pro (monthly)", "P1M", "2.99", "P7D"),
)


def check(response, what):
    if response.status_code >= 300:
        sys.exit(f"{what}: HTTP {response.status_code}: {response.text[:1500]}")
    return response.json() if response.text else {}


def money(currency, amount):
    value = Decimal(amount)
    units = int(value)
    return {"currencyCode": currency, "units": str(units), "nanos": int((value - units) * 1_000_000_000)}


def convert(session, package, price):
    converted = check(session.post(f"{API}/{package}/pricing:convertRegionPrices", json={"price": price}),
                      "convert prices")
    version = converted.get("regionVersion", {}).get("version", REGIONS_VERSION)
    prices = {code: info["price"] for code, info in converted.get("convertedRegionPrices", {}).items()}
    return prices, converted.get("convertedOtherRegionsPrice", {}), version


def region_prices(session, package, usd):
    """The USD price converted for every region, plus the regions version."""
    prices, other, version = convert(session, package, money("USD", usd))
    prices["US"] = money("USD", usd)
    return prices, other, version


def create_lifetime(session, package):
    sku, title, usd = LIFETIME
    prices, _, version = region_prices(session, package, usd)
    body = {
        "packageName": package,
        "productId": sku,
        "listings": [{"languageCode": "en-US", "title": title, "description": DESCRIPTION}],
        "purchaseOptions": [{
            "purchaseOptionId": OPTION_ID,
            "buyOption": {"legacyCompatible": True, "multiQuantityEnabled": False},
            "regionalPricingAndAvailabilityConfigs": [
                {"regionCode": code, "price": price, "availability": "AVAILABLE"}
                for code, price in prices.items()],
        }],
    }
    check(session.patch(f"{API}/{package}/onetimeproducts/{sku}",
                        params={"allowMissing": "true", "regionsVersion.version": version,
                                "updateMask": "listings,purchaseOptions"},
                        json=body), f"{sku} create")
    saved = check(session.get(f"{API}/{package}/oneTimeProducts/{sku}"), f"{sku} read")
    if saved["purchaseOptions"][0].get("state") != "ACTIVE":
        check(session.post(f"{API}/{package}/oneTimeProducts/{sku}/purchaseOptions:batchUpdateStates",
                           json={"requests": [{"activatePurchaseOptionRequest": {
                               "packageName": package, "productId": sku, "purchaseOptionId": OPTION_ID}}]}),
              f"{sku} activate")
    print(f"{sku}: active in {len(prices)} regions")


def create_subscription(session, package, sku, plan, title, period, usd, trial):
    prices, other, version = region_prices(session, package, usd)
    base_plan = {
        "basePlanId": plan,
        "autoRenewingBasePlanType": {
            "billingPeriodDuration": period,
            "gracePeriodDuration": "P14D",
            "resubscribeState": "RESUBSCRIBE_STATE_ACTIVE",
            "prorationMode": "SUBSCRIPTION_PRORATION_MODE_CHARGE_ON_NEXT_BILLING_DATE",
            "legacyCompatible": True,
        },
        "regionalConfigs": [
            {"regionCode": code, "newSubscriberAvailability": True, "price": price}
            for code, price in prices.items()],
    }
    if other.get("usdPrice") and other.get("eurPrice"):
        base_plan["otherRegionsConfig"] = {
            "usdPrice": other["usdPrice"], "eurPrice": other["eurPrice"], "newSubscriberAvailability": True}
    body = {
        "packageName": package,
        "productId": sku,
        "basePlans": [base_plan],
        "listings": [{"languageCode": "en-US", "title": title, "benefits": BENEFITS,
                      "description": DESCRIPTION}],
    }
    existing = session.get(f"{API}/{package}/subscriptions/{sku}")
    active = existing.status_code == 200 and existing.json().get("basePlans", [{}])[0].get("state") == "ACTIVE"
    if existing.status_code == 404:
        check(session.post(f"{API}/{package}/subscriptions",
                           params={"productId": sku, "regionsVersion.version": version}, json=body),
              f"{sku} create")
    else:
        check(existing, f"{sku} read")
        check(session.patch(f"{API}/{package}/subscriptions/{sku}",
                            params={"regionsVersion.version": version, "updateMask": "listings,basePlans"},
                            json=body), f"{sku} update")
    if not active:
        check(session.post(f"{API}/{package}/subscriptions/{sku}/basePlans/{plan}:activate", json={}),
              f"{sku} activate")
    print(f"{sku}/{plan}: active in {len(prices)} regions")
    create_trial(session, package, sku, plan, trial, list(prices), version)


def create_trial(session, package, sku, plan, trial, regions, version):
    """A free trial for people who have never subscribed to anything in the app."""
    offers = f"{API}/{package}/subscriptions/{sku}/basePlans/{plan}/offers"
    existing = session.get(f"{offers}/{TRIAL_OFFER}")
    if existing.status_code == 404:
        body = {
            "packageName": package, "productId": sku, "basePlanId": plan, "offerId": TRIAL_OFFER,
            "phases": [{
                "recurrenceCount": 1, "duration": trial,
                "regionalConfigs": [{"regionCode": code, "free": {}} for code in regions],
                "otherRegionsConfig": {"free": {}},
            }],
            "targeting": {"acquisitionRule": {"scope": {"anySubscriptionInApp": {}}}},
            "regionalConfigs": [{"regionCode": code, "newSubscriberAvailability": True} for code in regions],
            "otherRegionsConfig": {"otherRegionsNewSubscriberAvailability": True},
        }
        check(session.post(offers, params={"offerId": TRIAL_OFFER, "regionsVersion.version": version}, json=body),
              f"{sku} trial create")
    else:
        check(existing, f"{sku} trial read")
    saved = check(session.get(f"{offers}/{TRIAL_OFFER}"), f"{sku} trial read")
    if saved.get("state") != "ACTIVE":
        check(session.post(f"{offers}/{TRIAL_OFFER}:activate", json={}), f"{sku} trial activate")
    print(f"{sku}/{plan}: {trial} free trial active")


def main():
    package = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_PACKAGE
    key = sys.argv[2] if len(sys.argv) > 2 else str(DEFAULT_KEY)
    credentials = service_account.Credentials.from_service_account_file(
        key, scopes=["https://www.googleapis.com/auth/androidpublisher"])
    credentials.refresh(Request())
    session = requests.Session()
    session.headers["Authorization"] = f"Bearer {credentials.token}"
    create_lifetime(session, package)
    for subscription in SUBSCRIPTIONS:
        create_subscription(session, package, *subscription)


if __name__ == "__main__":
    main()
