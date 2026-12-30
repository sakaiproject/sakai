import "../sakai-picture-changer.js";
import * as data from "./data.js";
import { elementUpdated, expect, fixture, html } from "@open-wc/testing";
import { checkImagePan } from "../../../test/image-pan.js";
import fetchMock from "fetch-mock";
describe("sakai-picture-changer tests", () => {

  beforeEach(() => {
    fetchMock.mockGlobal();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(/\/api\/users\/me\/profile\/image\/details/, { status: "SUCCESS", url: "/packages/sakai-picture-changer/test/images/orville.jpeg" })
      .get(/\/api\/users\/blank\/profile\/image\/details/, { status: "SUCCESS", isDefault: true })
      .get("*", 500);
  });

  afterEach(() => {
    fetchMock.hardReset();
  });


  window.top.portal = { locale: "en_GB" };

  it("moves the image in the direction of each pan arrow", async () => {

    const editor = await fixture(html`<sakai-picture-changer user-id="me"></sakai-picture-changer>`);
    await checkImagePan(editor);
  });

  it ("renders correctly", async () => {

    const el = await fixture(html`
      <sakai-picture-changer></sakai-picture-changer>
    `);

    await elementUpdated(el);

    expect(el.renderRoot.querySelector("#image")).to.not.exist;
  });
});
