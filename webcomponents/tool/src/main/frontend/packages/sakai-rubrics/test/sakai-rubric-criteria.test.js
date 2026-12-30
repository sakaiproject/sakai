import "../sakai-rubric.js";
import "../sakai-rubric-criteria.js";
import "../sakai-rubric-criterion-edit.js";
import * as data from "./data.js";
import { elementUpdated, expect, fixture, html, oneEvent, waitUntil } from "@open-wc/testing";
import fetchMock from "fetch-mock";

window.sakai = window.sakai || {
  editor: {
    launch: () => ({ focus: () => "", on: () => "", setData: () => "" })
  },
};

describe("sakai-rubric-criteria tests", () => {

  beforeEach(() => {
    fetchMock.mockGlobal();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .put(data.rubric4CriteriaSortUrl, () => ({ ...data.rubric4, version: (data.rubric4.version ?? 0) + 1 }))
      .patch(data.rubric4OwnerUrl, () => ({ ...data.rubric4, version: (data.rubric4.version ?? 0) + 1 }), { name: "saveRubric" })
      .patch(data.rubric4Criteria5Url, 200)
      .patch(data.rubric4Criteria6Url, 200)
      .get("*", 500);
  });

  afterEach(() => {
    fetchMock.hardReset();
  });


  for (const locale of [ "en-US", "es-ES", "ar-EG" ]) {
    it (`validates rating points with and without a configured range (${locale})`, async () => {

      const rubric = structuredClone(data.rubric4);
      rubric.criteria[1].pointrange = { low: 0, high: 2 };
      const el = await fixture(html`
        <sakai-rubric site-id="${data.siteId}" .rubric=${rubric}></sakai-rubric>
      `);

      await waitUntil(() => el.querySelector(".rubric-toggle"));
      el.querySelector(".rubric-toggle").click();
      await waitUntil(() => el.querySelectorAll("sakai-rubric-criterion-rating-edit button").length);

      for (const criterion of rubric.criteria) {
        const rating = criterion.ratings[0];
        const url = `/api/sites/${rubric.ownerId}/rubrics/${rubric.id}/criteria/${criterion.id}/ratings/${rating.id}`;
        fetchMock.post(url, ({ options }) => ({
          ...JSON.parse(options.body),
          version: (rating.version ?? 0) + 1,
          rubricVersion: (rubric.version ?? 0) + 1,
        }));
        const editor = el.querySelector(`[data-rating-id="${rating.id}"] sakai-rubric-criterion-rating-edit`);
        const modal = editor.querySelector(".modal");
        const shown = oneEvent(modal, "shown.bs.modal");
        editor.querySelector("button[data-bs-toggle=modal]").click();
        await shown;

        editor.locale = locale;
        editor.requestUpdate();
        await editor.updateComplete;
        const input = editor.renderRoot.querySelector("input[name=quantity]");
        const save = modal.querySelector("button.btn-primary");
        // Existing integer ratings must remain editable with ASCII digits in every locale.
        expect(input.value).to.equal(String(rating.points));
        input.value = "";
        save.click();
        expect(input.validity.valid).to.be.false;
        expect(fetchMock.callHistory.calls(url)).to.have.length(0);
        expect(modal.classList.contains("show")).to.be.true;

        if (criterion.pointrange) {
          for (const outsideRange of [ "-1", "3" ]) {
            input.value = outsideRange;
            save.click();
            expect(input.validity.customError).to.be.true;
            expect(fetchMock.callHistory.calls(url)).to.have.length(0);
            expect(modal.classList.contains("show")).to.be.true;
          }
        }

        for (const invalid of [ "abc", "1,2,3", "1.2.3" ]) {
          input.value = invalid;
          save.click();
          expect(input.validity.valid).to.be.false;
          expect(fetchMock.callHistory.calls(url)).to.have.length(0);
        }
        const points = criterion.pointrange ? 1.5 : 2.5;
        input.value = locale === "es-ES" ? String(points).replace(".", ",") : String(points);
        const hidden = oneEvent(modal, "hidden.bs.modal");
        save.click();
        expect(input.validity.valid).to.be.true;
        await hidden;
        await waitUntil(() => fetchMock.callHistory.calls(url).length === 1);
        const saved = JSON.parse(fetchMock.callHistory.lastCall(url).options.body);
        expect(saved.points).to.equal(points);
      }
    });
  }

  async function openWeightedRubric(weights, draft = false) {
    const rubric = structuredClone(data.rubric4);
    rubric.version = 0;
    rubric.draft = draft;
    rubric.weighted = true;
    rubric.criteria = weights.map((weight, i) => ({
      id: i + 5, title: `Criterion ${i + 1}`,
      ratings: [ { id: i * 2 + 1, points: 1 }, { id: i * 2 + 2, points: 2 } ],
      weight,
    }));
    const el = await fixture(html`<sakai-rubric site-id="${data.siteId}" .rubric=${rubric}></sakai-rubric>`);
    await waitUntil(() => el.querySelector(".rubric-toggle"));
    el.querySelector(".rubric-toggle").click();
    await waitUntil(() => el.querySelector(".save-weights"));
    return el;
  }

  function enterWeight(input, value) {
    input.value = value;
    input.dispatchEvent(new Event("input", { bubbles: true }));
  }

  it ("updates previews even when the total stays invalid and allows saving only as a draft", async () => {
    const el = await openWeightedRubric([ 40, 50 ], true);
    const [ first, second ] = el.querySelectorAll("input[data-criterion-id]");
    enterWeight(first, "30");
    enterWeight(second, "60");
    el.querySelector("button.draft").click();
    await elementUpdated(el);
    expect(Array.from(el.querySelectorAll(".points b"), b => b.textContent.trim()))
      .to.deep.equal([ "(0.3)", "(0.6)", "(0.6)", "(1.2)" ]);
    expect(el.querySelector(".invalid-weight-banner").classList.contains("d-none")).to.be.false;
    expect(fetchMock.callHistory.calls("saveRubric")).to.have.length(0);

    const save = el.querySelector(".save-weights");
    save.click();
    save.click();
    await waitUntil(() => !el.querySelector(".sak-banner-success").classList.contains("d-none"));
    const calls = fetchMock.callHistory.calls("saveRubric");
    expect(calls).to.have.length(1);
    expect(new Headers(calls[0].options.headers).get("If-Match")).to.equal("\"0\"");
    expect(JSON.parse(calls[0].options.body)).to.deep.equal([
      { op: "test", path: "/criteria/0/id", value: 5 },
      { op: "replace", path: "/criteria/0/weight", value: 30 },
      { op: "test", path: "/criteria/1/id", value: 6 },
      { op: "replace", path: "/criteria/1/weight", value: 60 },
    ]);
  });

  it ("keeps a trailing decimal comma while typing and publishes the latest weights", async () => {
    const el = await openWeightedRubric([ 50, 50 ], true);
    const [ first, second ] = el.querySelectorAll("input[data-criterion-id]");
    enterWeight(first, "60,");
    await elementUpdated(el);
    expect(first.value).to.equal("60,");
    expect(el.querySelector("button.draft").getAttribute("aria-disabled")).to.equal("true");

    enterWeight(first, "60,125");
    enterWeight(second, "39,874");
    el.querySelector("button.draft").click();
    await waitUntil(() => fetchMock.callHistory.called("saveRubric"));
    const patch = JSON.parse(fetchMock.callHistory.lastCall("saveRubric").options.body);
    expect(patch).to.deep.include({ op: "replace", path: "/draft", value: false });
    expect(patch.filter(op => op.path.endsWith("/weight")).map(op => op.value)).to.deep.equal([ 60.125, 39.874 ]);
  });

  it ("blocks malformed weights even when the previous weights were valid", async () => {
    const el = await openWeightedRubric([ 50, 50 ], true);
    const input = el.querySelector("input[data-criterion-id]");
    for (const value of [ "1.000,5", "33,33xyz" ]) {
      enterWeight(input, value);
      el.querySelector("button.draft").click();
      await el.saveCriterionWeights();
      expect(input.validity.valid).to.be.false;
      expect(fetchMock.callHistory.calls("saveRubric")).to.have.length(0);
    }
    enterWeight(input, "50,0");
    expect(input.validity.valid).to.be.true;
  });

  it ("explains incomplete weights after changing a new published rubric to weighted", async () => {
    const rubric = structuredClone(data.rubric4);
    rubric.draft = false;
    rubric.weighted = false;
    rubric.criteria.forEach(criterion => criterion.weight = 0);
    const el = await fixture(html`
      <sakai-rubric site-id="${data.siteId}" .rubric=${rubric}></sakai-rubric>
    `);
    await waitUntil(() => el.renderRoot.querySelector(".rubric-toggle"));
    el.renderRoot.querySelector(".rubric-toggle").click();
    el.renderRoot.querySelector("button.weighted").click();
    await waitUntil(() => el.renderRoot.querySelector(".save-weights"));
    const save = el.renderRoot.querySelector(".save-weights");
    expect(save.disabled).to.be.false;
    const initialHelp = el.renderRoot.querySelector(".weight-save-help");
    expect(initialHelp.getAttribute("role")).to.equal("status");
    expect(initialHelp.textContent).to.equal("");
    expect(initialHelp.classList.contains("sak-banner-warn")).to.be.false;
    const input = el.renderRoot.querySelector("input[data-criterion-id]");
    expect(input.value).to.equal("100");
    input.value = "50";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await waitUntil(() => save.disabled);
    const help = el.renderRoot.querySelector(".weight-save-help");
    expect(help).to.equal(initialHelp);
    expect(help.classList.contains("sak-banner-warn")).to.be.true;
    expect(help.textContent).to.contain("100%");
    expect(help.textContent).to.contain("Save as Draft");
    expect(help.textContent).to.contain("unlink it");
    expect(save.getAttribute("aria-describedby")).to.equal(help.id);
    const savesBefore = fetchMock.callHistory.calls(data.rubric4OwnerUrl).length;
    save.click();
    expect(fetchMock.callHistory.calls(data.rubric4OwnerUrl)).to.have.length(savesBefore);
    el.renderRoot.querySelector("button.draft").click();
    await waitUntil(() => !save.disabled);
    expect(el.renderRoot.querySelector(".weight-save-help")).to.equal(help);
    expect(help.textContent).to.equal("");
    expect(help.classList.contains("sak-banner-warn")).to.be.false;
    save.click();
    await waitUntil(() => !el.renderRoot.querySelector(".sak-banner-success").classList.contains("d-none"));
    expect(JSON.parse(fetchMock.callHistory.lastCall(data.rubric4OwnerUrl).options.body))
      .to.deep.include({ op: "replace", path: "/criteria/0/weight", value: 50 });
  });

  it ("keeps the criterion order when switching to draft", async () => {

    const el = await openWeightedRubric([ 60, 40 ]);
    const order = () => Array.from(el.querySelectorAll("div.criterion-row"), row => row.dataset.criterionId);
    expect(order()).to.deep.equal([ "5", "6" ]);

    const reorderer = el.querySelector("sakai-reorderer[drop-class='criterion-row']");
    reorderer.dispatchEvent(new CustomEvent("reordered", {
      detail: { reorderedIds: [ 6, 5 ], data: { criterionId: 6, reorderableId: 6 } },
    }));
    await elementUpdated(el);
    expect(order()).to.deep.equal([ "6", "5" ]);

    el.querySelector("button.draft").click();
    await waitUntil(() => fetchMock.callHistory.called("saveRubric"));
    expect(order()).to.deep.equal([ "6", "5" ]);
  });

  it ("validates the total at the precision stored by the service", async () => {
    const el = await openWeightedRubric([ 33.335, 33.33, 33.33 ]);
    const save = el.querySelector(".save-weights");
    expect(save.disabled).to.be.false;
    expect(el.querySelector(".action-buttons .card").textContent).to.contain("100%");
    const [ , second, third ] = el.querySelectorAll("input[data-criterion-id]");
    enterWeight(second, "33.335");
    enterWeight(third, "33.3349999");
    await elementUpdated(el);
    expect(save.disabled).to.be.true;
    enterWeight(third, "33.3349");
    await elementUpdated(el);
    expect(save.disabled).to.be.false;
  });
});
