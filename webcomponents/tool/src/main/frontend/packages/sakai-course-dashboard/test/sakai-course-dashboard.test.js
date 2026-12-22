import "../sakai-course-dashboard.js";
import * as imageEditor from "../../sakai-image-editor/test/data.js";
import * as data from "./data.js";
import { elementUpdated, expect, fixture, fixtureCleanup, html, waitUntil } from "@open-wc/testing";
import fetchMock from "fetch-mock";

describe("sakai-course-dashboard tests", () => {

  const customImage = "/packages/sakai-image-editor/test/images/orville.jpeg";
  const defaultImage = "/webcomponents/images/central_park_lamp.jpg";

  beforeEach(() => {
    fetchMock.mockGlobal();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.dialogContentI18nUrl, data.dialogContentI18n)
      .get(imageEditor.i18nUrl, imageEditor.i18n)
      .get(data.dashboardUrl, { ...data.dashboardData, showImage: true, image: customImage })
      .get(data.widgetPanelI18nUrl, data.widgetPanelI18n)
      .get(data.toolnamesI18nUrl, data.toolnamesI18n)
      .get(`/api/users/${data.userId}/dashboard`, { widgetFilters: {} });
  });

  afterEach(() => {
    fixtureCleanup();
    fetchMock.hardReset();
  });

  async function resetImage(el) {
    el.querySelector("#course-dashboard-edit").click();
    const reset = () => el.querySelector("#image-editor-modal .modal-footer .btn-link");
    await waitUntil(reset);
    reset().click();
    await waitUntil(() => el.querySelector(".course-dashboard-header-image").getAttribute("src") === defaultImage);
  }

  it("previews the default image and restores the custom image on cancel", async () => {

    const el = await fixture(html`<sakai-course-dashboard user-id="${data.userId}" site-id="${data.siteId}"></sakai-course-dashboard>`);
    await waitUntil(() => el.querySelector("#course-dashboard-edit"));
    await resetImage(el);
    el.querySelector("#course-dashboard-cancel").click();
    await elementUpdated(el);
    expect(el.querySelector(".course-dashboard-header-image").getAttribute("src")).to.equal(customImage);
    expect(fetchMock.callHistory.calls({ method: "PUT" })).to.be.empty;
  });

  it("restores the image and warns when saving a reset fails", async () => {

    fetchMock.put(data.dashboardUrl, 500);
    const el = await fixture(html`<sakai-course-dashboard user-id="${data.userId}" site-id="${data.siteId}"></sakai-course-dashboard>`);
    await waitUntil(() => el.querySelector("#course-dashboard-edit"));
    await resetImage(el);
    el.querySelector("#course-dashboard-save").click();
    await waitUntil(() => el.querySelector("#course-dashboard-image-error"));
    expect(el.querySelector("#course-dashboard-image-error").textContent).to.include("Could not reset the course image.");
    expect(el.querySelector(".course-dashboard-header-image").getAttribute("src")).to.equal(customImage);
    expect(JSON.parse(fetchMock.callHistory.lastCall({ method: "PUT" }).options.body).resetImage).to.equal(true);
  });

  it("renders in user mode correctly", async () => {

    const el = await fixture(html`
      <sakai-course-dashboard
          user-id="${data.userId}"
          site-id="${data.siteId}">
      </sakai-course-dashboard>
    `);

    await waitUntil(() => el.data);
    await elementUpdated(el);
    await expect(el).to.be.accessible();

    const editBtn = el.querySelector("#course-dashboard-edit");
    expect(editBtn).to.exist;
    expect(editBtn.querySelector(".si-edit")).to.exist;

    const available = el.querySelector(".dashboard-widgets-available");
    expect(available).to.exist;
    expect(available.textContent).to.include("1");
  });
});
