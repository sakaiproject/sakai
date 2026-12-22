import { expect, fixture, html, waitUntil } from "@open-wc/testing";
import fetchMock from "fetch-mock";
import sinon from "sinon";
import * as data from "./data.js";

describe("Notification push registration", () => {

  afterEach(() => {
    sinon.restore();
    fetchMock.hardReset();
  });

  it("keeps live updates and offers retry when registration is unconfirmed and storage is blocked", async () => {

    sinon.define(window, "portal", { user: { id: "current-user" } });
    const subscription = {
      endpoint: "https://example.org/push",
      toJSON: () => ({ keys: { auth: "auth", p256dh: "key" } }),
    };
    sinon.stub(navigator.serviceWorker, "register").resolves({
      active: true,
      pushManager: {
        getSubscription: async () => subscription,
        subscribe: async () => subscription,
      },
    });
    let permission = "default";
    sinon.stub(Notification, "permission").get(() => permission);
    const requestPermission = sinon.stub(Notification, "requestPermission");
    requestPermission.onFirstCall().resolves("default");
    requestPermission.onSecondCall().callsFake(async () => {
      permission = "granted";
      return permission;
    });
    for (const method of [ "getItem", "setItem" ]) {
      sinon.stub(Storage.prototype, method).callThrough()
        .withArgs(sinon.match(/^sakai-push-/).or(sinon.match("last-sakai-user"))).throws(new DOMException("Blocked", "SecurityError"));
    }

    fetchMock.mockGlobal()
      .get(data.i18nUrl, data.i18n)
      .get(data.profileI18nUrl, data.profileI18n)
      .get(data.notificationsUrl, [])
      .get("/api/keys/sakaipush", "public-key")
      .postOnce("/api/users/me/pushEndpoint", { throws: new TypeError("Response lost") })
      .post("/api/users/me/pushEndpoint", 200);

    await import("../sakai-notifications.js");
    const openPanel = async () => {
      const el = await fixture(html`
        <sakai-notifications push-enabled url="${data.notificationsUrl}"></sakai-notifications>
      `);
      await el.loadNotifications();
      return el;
    };
    const enable = el => el.querySelector("button[aria-label='Enable push notifications']");
    const hasTest = el => [ ...el.querySelectorAll("button") ].some(button => button.textContent.trim() === "Test");

    const initial = await openPanel();
    const accept = async () => {
      await waitUntil(() => enable(initial) && !enable(initial).disabled);
      enable(initial).click();
      await initial.updateComplete;
      initial.querySelector("button.btn-primary").click();
    };
    await accept(); // Dismiss the first permission prompt.
    await accept();
    await waitUntil(() => initial.textContent.includes("Could not enable push notifications"));

    const reopened = await openPanel();
    await waitUntil(() => reopened.textContent.includes("Could not enable push notifications"));
    const deliver = to => navigator.serviceWorker.dispatchEvent(
      new MessageEvent("message", { data: { ...data.notifications[0], to } }));
    deliver("previous-user");
    deliver(undefined);
    expect(reopened.notifications).to.be.empty;
    deliver("current-user");
    expect(reopened.notifications).to.have.length(1);

    enable(reopened).click();
    await waitUntil(() => hasTest(reopened));
    expect(enable(reopened)).to.be.null;

    const registered = await openPanel();
    await waitUntil(() => hasTest(registered));
  });
});
