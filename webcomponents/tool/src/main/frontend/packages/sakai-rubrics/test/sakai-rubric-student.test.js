import "../sakai-rubric-student.js";
import "../sakai-rubric-student-button.js";
import "../sakai-rubrics-utils.js";
import * as data from "./data.js";
import { loadProperties } from "@sakai-ui/sakai-i18n";
import { expect, html, fixture, waitUntil } from "@open-wc/testing";
import fetchMock from "fetch-mock";

window.sakai = window.sakai || {
  editor: {
    launch: () => ({ focus: () => "", on: () => "" })
  },
};

describe("sakai-rubric-student tests", () => {

  beforeEach(() => {
    fetchMock.mockGlobal();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.rubric1Url, data.rubric1)
      .get(data.associationUrl, data.association)
      .get(data.evaluationUrl, data.evaluation)
      .get(`${data.evaluationUrl}?isPeer=true`, data.evaluation)
      .get("*", 500);
  });

  afterEach(() => {
    fetchMock.hardReset();
    document.getElementById("rubric-preview")?.remove();
    if (window.top.rubrics?.utils) {
      window.top.rubrics.utils.lightbox = null;
    }
  });


  it("uses the supplied rubric without requesting the association for each grade button", async () => {
    const el = await fixture(html`
      <sakai-rubric-student-button rubric-id="${data.rubric1.id}" site-id="${data.siteId}"
          dont-check-association tool-id="${data.toolId}" entity-id="${data.entityId}" instructor>
      </sakai-rubric-student-button>
    `);

    await waitUntil(() => el.querySelector("a"));
    expect(fetchMock.callHistory.called(data.associationUrl)).to.be.false;
  });

  it("still checks the association for a student with a supplied rubric ID", async () => {
    const el = await fixture(html`
      <sakai-rubric-student-button rubric-id="${data.rubric1.id}" site-id="${data.siteId}"
          tool-id="${data.toolId}" entity-id="${data.entityId}">
      </sakai-rubric-student-button>
    `);

    await waitUntil(() => el.querySelector("a"));
    expect(fetchMock.callHistory.called(data.associationUrl)).to.be.true;
  });

  it ("renders a rubric student correctly", async () => {

    const el = await fixture(html`
      <sakai-rubric-student site-id="${data.siteId}"
          tool-id="${data.toolId}"
          entity-id="${data.entityId}"
          evaluated-item-id="${data.evaluatedItemId}"
          evaluated-item-owner-id="${data.evaluatedItemOwnerId}">
      </sakai-rubric-student>
    `);

    await el.updateComplete;

    await waitUntil(() => el.querySelector(".rubric-details"), "No .rubric-details created");
    expect(el.querySelector("sakai-rubric-criterion-preview")).to.not.exist;
    expect(el.querySelector(`select[aria-label="${el._i18n.rubric_view_selection_title}"]`)).to.not.exist;

    await el.updateComplete;
    expect(el.querySelector("sakai-rubric-criterion-student")).to.exist;

    await expect(el).to.be.accessible();
  });

  it ("shows saved points without a selected rating and includes them in the total", async () => {

    const evaluation = {
      criterionOutcomes: [
        { criterionId: 1, selectedRatingId: null, pointsAdjusted: false, points: 2.5 },
        { criterionId: 3, selectedRatingId: 4, pointsAdjusted: true, points: 1.25 },
      ],
    };
    fetchMock.removeRoutes();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.rubric1Url, structuredClone(data.rubric1))
      .get(data.associationUrl, data.association)
      .get(data.evaluationUrl, evaluation)
      .get("*", 500);

    const el = await fixture(html`
      <sakai-rubric-student site-id="${data.siteId}"
          tool-id="${data.toolId}"
          entity-id="${data.entityId}"
          evaluated-item-id="${data.evaluatedItemId}"
          evaluated-item-owner-id="${data.evaluatedItemOwnerId}">
      </sakai-rubric-student>
    `);

    await waitUntil(() => el.querySelector(".total-points strong"));
    const scores = Array.from(el.querySelectorAll(".rubric-grading-points-value .points-display"), score => score.textContent.trim());
    expect(scores).to.deep.equal([ "2.5", "1.25" ]);
    expect(el.querySelector(".total-points strong").textContent.trim()).to.equal("3.75");
  });

  it ("shows precise criterion scores while rounding only the total", async () => {

    const points = [ 1.000999, 2.000999, 3.000999, 4.000999, 5.000999 ];
    const criteria = points.map((_, index) => ({
      ...structuredClone(data.criterion1),
      id: index + 1,
      ratings: [ { ...data.criterion1.ratings[0], id: index + 1 } ],
    }));

    for (const [ locale, decimalSeparator ] of [ [ "en-US", "." ], [ "de-DE", "," ] ]) {
      for (const pointsAdjusted of [ true, false ]) {
        const outcomes = points.map((value, index) => ({
          criterionId: index + 1,
          selectedRatingId: index + 1,
          points: value,
          pointsAdjusted,
        }));
        const el = await fixture(html`
          <sakai-rubric-criterion-student
              .locale=${locale}
              .criteria=${structuredClone(criteria)}
              .association=${data.association}
              .outcomes=${outcomes}>
          </sakai-rubric-criterion-student>
        `);

        await waitUntil(() => el.renderRoot.querySelectorAll(".criterion-row").length === 5, "No criterion rows rendered");

        const displayedPoints = [ ...el.renderRoot.querySelectorAll(".criterion-actions .points-display") ]
          .map(element => element.textContent.trim());
        expect(displayedPoints).to.deep.equal(points.map(value => String(value).replace(".", decimalSeparator)));
        expect(el.renderRoot.querySelector(".total-points strong").textContent.trim()).to.equal("15");
      }
    }
  });

  it ("rubric student preview renders correctly", async () => {

    const el = await fixture(html`
      <sakai-rubric-student site-id="${data.siteId}" rubric-id="1" preview="true"></sakai-rubric-student>
    `);

    await el.updateComplete;

    await expect(el).to.be.accessible();

    await waitUntil(() => el.querySelector("sakai-rubric-criterion-preview"), "No sakai-rubric-criterion-preview created");
  });

  it("uses weighted totals when the weight flag arrives after the outcomes", async () => {
    const outcomes = [
      { criterionId: 9, selectedRatingId: 10, points: 1.46 },
      { criterionId: 10, selectedRatingId: 12, points: 0.005 },
    ];
    const el = await fixture(html`
      <sakai-rubric-criterion-student
          .criteria=${structuredClone(data.weightedCriteria)}
          .association=${data.weightedAssociation}
          .outcomes=${outcomes}>
      </sakai-rubric-criterion-student>
    `);
    await waitUntil(() => el.renderRoot.querySelector(".rubric-totals strong"));
    el.weighted = true;
    await el.updateComplete;
    expect(el.renderRoot.querySelector(".rubric-totals strong").textContent.trim()).to.equal("1.47");
  });

  it("shows weights in both graded and preview rubrics", async () => {
    fetchMock.removeRoutes();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.associationUrl, data.association)
      .get(data.rubric1Url, { ...structuredClone(data.weightedRubric), id: data.rubric1.id })
      .get(data.evaluationUrl, {
        criterionOutcomes: [
          { criterionId: 9, selectedRatingId: 10, points: 1.2 },
          { criterionId: 10, selectedRatingId: 12, points: 0.8 },
        ],
      });

    const el = await fixture(html`
      <sakai-rubric-student site-id="${data.siteId}"
          tool-id="${data.toolId}" entity-id="${data.entityId}"
          evaluated-item-id="${data.evaluatedItemId}" evaluated-item-owner-id="${data.evaluatedItemOwnerId}">
      </sakai-rubric-student>
    `);
    const texts = selector => Array.from(el.renderRoot.querySelectorAll(selector), node => node.textContent.trim());
    await waitUntil(() => el.renderRoot.querySelector(".rubric-totals"));
    expect(texts(".criterion-weight span:nth-child(2)")).to.deep.equal([ "60", "40" ]);
    expect(texts(".criterion-ratings .rating-item:last-child .points b")).to.deep.equal([ "(1.2)", "(0.8)" ]);
    expect(texts(".rubric-totals strong")).to.deep.equal([ "2" ]);

    const graded = el.renderRoot.querySelector("sakai-rubric-criterion-student");
    graded.setAttribute("preview", "");
    await graded.updateComplete;
    expect(graded.preview).to.be.true;
    expect(graded.renderRoot.querySelector(".rubric-totals")).to.not.exist;

    el.setAttribute("force-preview", "");
    await waitUntil(() => el.renderRoot.querySelector("sakai-rubric-criterion-preview .criterion-weight"));
    expect(texts(".criterion-weight span:nth-child(2)")).to.deep.equal([ "60", "40" ]);
    expect(texts(".criterion-ratings .rating-item:last-child .points b")).to.deep.equal([ "(1.2)", "(0.8)" ]);
    expect(el.renderRoot.querySelector(".rubric-totals")).to.not.exist;
  });

  it ("shows summary views for instructors", async () => {

    const el = await fixture(html`
      <sakai-rubric-student site-id="${data.siteId}"
          tool-id="${data.toolId}"
          entity-id="${data.entityId}"
          evaluated-item-id="${data.evaluatedItemId}"
          evaluated-item-owner-id="${data.evaluatedItemOwnerId}"
          instructor>
      </sakai-rubric-student>
    `);

    await waitUntil(() => el.querySelector(".rubric-details"), "No .rubric-details created");
    expect(el.querySelector(`select[aria-label="${el._i18n.rubric_view_selection_title}"]`)).to.exist;
  });

  it ("hides summary views for peer or self evaluation even when instructor is set", async () => {

    const el = await fixture(html`
      <sakai-rubric-student site-id="${data.siteId}"
          tool-id="${data.toolId}"
          entity-id="${data.entityId}"
          evaluated-item-id="${data.evaluatedItemId}"
          evaluated-item-owner-id="${data.evaluatedItemOwnerId}"
          instructor
          is-peer-or-self>
      </sakai-rubric-student>
    `);

    await waitUntil(() => el.querySelector(".rubric-details"), "No .rubric-details created");
    expect(el.querySelector(`select[aria-label="${el._i18n.rubric_view_selection_title}"]`)).to.not.exist;
    expect(fetchMock.callHistory.called(`${data.evaluationUrl}?isPeer=true`)).to.be.true;
  });

  it ("renders completed self-assessment when student preview is hidden", async () => {

    fetchMock.removeRoutes();
    fetchMock
      .get(data.i18nUrl, data.i18n)
      .get(data.rubric1Url, data.rubric1)
      .get(data.associationUrl, {
        ...data.association,
        parameters: {
          ...data.association.parameters,
          hideStudentPreview: 1,
          studentSelfReport: 1,
        },
      })
      .get(data.evaluationUrl, data.evaluation)
      .get(`${data.evaluationUrl}?isPeer=true`, data.evaluation)
      .get("*", 500);

    const el = await fixture(html`
      <sakai-rubric-student site-id="${data.siteId}"
          tool-id="${data.toolId}"
          entity-id="${data.entityId}"
          evaluated-item-id="${data.evaluatedItemId}"
          evaluated-item-owner-id="${data.evaluatedItemOwnerId}"
          is-peer-or-self>
      </sakai-rubric-student>
    `);

    await waitUntil(() => el.querySelector(".rubric-details"), "No .rubric-details created");
    await waitUntil(() => el.querySelector("sakai-rubric-criterion-student"), "No sakai-rubric-criterion-student created");

    const criterionStudent = el.querySelector("sakai-rubric-criterion-student");
    await waitUntil(() => criterionStudent.querySelector(".criterion-row"), "No criteria rendered");

    expect(el.querySelector(`select[aria-label="${el._i18n.rubric_view_selection_title}"]`)).to.not.exist;
    expect(fetchMock.callHistory.called(`${data.evaluationUrl}?isPeer=true`)).to.be.true;
  });

  it ("showRubric sets is-peer-or-self and hides summary views", async () => {

    window.top.rubrics.utils.initLightbox(await loadProperties("rubrics"), data.siteId);

    window.top.rubrics.utils.showRubric(data.rubric1.id, {
      "tool-id": data.toolId,
      "entity-id": data.entityId,
      "evaluated-item-id": data.evaluatedItemId,
      "evaluated-item-owner-id": data.evaluatedItemOwnerId,
      instructor: true,
      "is-peer-or-self": true,
    });

    const el = document.querySelector("sakai-rubric-student");
    await waitUntil(() => el.querySelector(".rubric-details"), "No .rubric-details created");
    expect(el.hasAttribute("is-peer-or-self")).to.be.true;
    expect(el.isPeerOrSelf).to.be.true;
    expect(el.querySelector(`select[aria-label="${el._i18n.rubric_view_selection_title}"]`)).to.not.exist;
    expect(fetchMock.callHistory.called(`${data.evaluationUrl}?isPeer=true`)).to.be.true;
  });
});
