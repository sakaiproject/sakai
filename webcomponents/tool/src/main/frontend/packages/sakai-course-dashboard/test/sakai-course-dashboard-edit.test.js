import "../sakai-course-dashboard.js";
import * as data from "./data.js";
import { elementUpdated, expect, fixture, fixtureCleanup, html, waitUntil } from "@open-wc/testing";
import fetchMock from "fetch-mock";

describe("sakai-course-dashboard edit tests", () => {

  afterEach(() => {
    fixtureCleanup();
    fetchMock.hardReset();
  });

  it("lets members change hero width when the site does not force it", async () => {

    fetchMock.mockGlobal();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.dialogContentI18nUrl, data.dialogContentI18n)
      .get(data.dashboardUrl, {
        ...data.dashboardData,
        siteEditable: false,
        layoutEditable: true,
        heroWidthForced: false,
      })
      .get(data.widgetPanelI18nUrl, data.widgetPanelI18n)
      .get(data.toolnamesI18nUrl, data.toolnamesI18n)
      .get(`/api/users/${data.userId}/dashboard`, { widgetFilters: {} });

    const el = await fixture(html`
      <sakai-course-dashboard
          user-id="${data.userId}"
          site-id="${data.siteId}">
      </sakai-course-dashboard>
    `);

    await waitUntil(() => el.data);
    await elementUpdated(el);

    el.querySelector("#course-dashboard-edit").click();
    await elementUpdated(el);

    expect(el.querySelector("#course-dashboard-show-image")).to.not.exist;
    expect(el.querySelector("#course-dashboard-force-hero-width")).to.not.exist;
    expect(el.querySelector(".course-dashboard-hero-control select")).to.exist;
  });

  it("hides member hero width controls when the site forces width", async () => {

    fetchMock.mockGlobal();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.dialogContentI18nUrl, data.dialogContentI18n)
      .get(data.dashboardUrl, {
        ...data.dashboardData,
        siteEditable: false,
        layoutEditable: true,
        heroWidthForced: true,
      })
      .get(data.widgetPanelI18nUrl, data.widgetPanelI18n)
      .get(data.toolnamesI18nUrl, data.toolnamesI18n)
      .get(`/api/users/${data.userId}/dashboard`, { widgetFilters: {} });

    const el = await fixture(html`
      <sakai-course-dashboard
          user-id="${data.userId}"
          site-id="${data.siteId}">
      </sakai-course-dashboard>
    `);

    await waitUntil(() => el.data);
    await elementUpdated(el);

    el.querySelector("#course-dashboard-edit").click();
    await elementUpdated(el);

    expect(el.querySelector("#course-dashboard-show-image")).to.not.exist;
    expect(el.querySelector(".course-dashboard-hero-control select")).to.not.exist;
    expect(el.querySelector(".course-dashboard-hero-chrome")).to.not.exist;
  });

  it("requests a site width update only when the editor changes the forced width", async () => {

    fetchMock.mockGlobal();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.dialogContentI18nUrl, data.dialogContentI18n)
      .get(data.dashboardUrl, { ...data.dashboardData, heroWidthForced: true })
      .get(data.widgetPanelI18nUrl, data.widgetPanelI18n)
      .get(data.toolnamesI18nUrl, data.toolnamesI18n)
      .get(`/api/users/${data.userId}/dashboard`, { widgetFilters: {} })
      .put(data.dashboardUrl, 200);

    const saves = () => fetchMock.callHistory.calls(data.dashboardUrl, { method: "PUT" });

    const el = await fixture(html`
      <sakai-course-dashboard
          user-id="${data.userId}"
          site-id="${data.siteId}">
      </sakai-course-dashboard>
    `);
    await waitUntil(() => el.querySelector("#course-dashboard-edit"));

    el.querySelector("#course-dashboard-edit").click();
    await elementUpdated(el);
    el.querySelector("#course-dashboard-save").click();
    await waitUntil(() => saves().length === 1);
    const ordinarySave = JSON.parse(saves()[0].options.body);
    expect(ordinarySave).not.to.have.property("updateSiteHeroWidth");
    expect(ordinarySave).not.to.have.property("heroWidthForced");

    el.querySelector("#course-dashboard-edit").click();
    await elementUpdated(el);
    const width = el.querySelector(".course-dashboard-hero-control select");
    width.value = "wide";
    width.dispatchEvent(new Event("change"));
    el.querySelector("#course-dashboard-save").click();
    await waitUntil(() => saves().length === 2);
    const widthSave = JSON.parse(saves()[1].options.body);
    expect(widthSave).to.include({ updateSiteHeroWidth: true, heroWidthForced: true, heroWidth: "wide" });
  });
});
