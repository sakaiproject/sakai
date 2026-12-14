import { RubricsElement } from "./RubricsElement.js";
import { html } from "lit";
import { rubricsApiMixin } from "./SakaiRubricsApiMixin.js";

export class SakaiRubricStudentButton extends rubricsApiMixin(RubricsElement) {

  static properties = {

    _rubricId: { state: true },
    siteId: { attribute: "site-id", type: String },
    entityId: { attribute: "entity-id", type: String },
    toolId: { attribute: "tool-id", type: String },
    evaluatedItemId: { attribute: "evaluated-item-id", type: String },
    evaluatedItemOwnerId: { attribute: "evaluated-item-owner-id", type: String },
    forcePreview: { attribute: "force-preview", type: Boolean },
    instructor: { type: Boolean },
    isPeerOrSelf: { attribute: "is-peer-or-self", type: Boolean },
  };

  constructor() {

    super();

    this.forcePreview = false;
  }

  set siteId(value) {

    this._siteId = value;
    this._i18nLoaded.then(r => this.initLightbox(r, value));
  }

  get siteId() { return this._siteId; }

  attributeChangedCallback(name, oldValue, newValue) {

    super.attributeChangedCallback(name, oldValue, newValue);

    const rubricId = this.getAttribute("rubric-id");
    if (rubricId && this.hasAttribute("dont-check-association")) {
      this._rubricId = rubricId;
    } else if (this.siteId && this.toolId && this.entityId) {
      this._setRubricId();
    }
  }

  shouldUpdate() {
    return super.shouldUpdate() && this._rubricId;
  }

  render() {

    return html`
      ${this.renderSaveError()}
      <a @click=${this.showRubric} href="javascript:;" title="${this._i18n.preview_rubric}">
        <span class="si si-sakai-rubrics"></span>
      </a>
    `;
  }

  _setRubricId() {

    this.apiGetAssociation()
      .then(association => {

        if (association && (this.instructor || !association.parameters.hideStudentPreview)) {
          this._rubricId = association.rubricId;
        }
      })
    .catch(error => console.error(error));
  }

  showRubric() {

    if (this.forcePreview) {
      this.showRubricLightbox(this._rubricId);
    } else {
      this.showRubricLightbox(this._rubricId, { "tool-id": this.toolId, "entity-id": this.entityId, "evaluated-item-id": this.evaluatedItemId, "evaluated-item-owner-id": this.evaluatedItemOwnerId, "instructor": this.instructor, "is-peer-or-self": this.isPeerOrSelf });
    }
  }

  releaseEvaluation() {

    let url = `/api/sites/${this.siteId}/rubric-evaluations/tools/${this.toolId}/items/${this.entityId}/evaluations/${this.evaluatedItemId}`;
    return fetch(url, { credentials: "include" })
    .then(r => {

      if (r.status === 200) {
        return r.json();
      }

      if (r.status !== 204) {
        throw new Error(`Network error while getting evaluation at ${url}`);
      }

      return null;
    })
    .then(async evaluation => {
      if (evaluation) {
        const evaluationStatus = 2;
        url = `/api/sites/${this.siteId}/rubric-evaluations/${evaluation.id}`;
        await fetch(url, {
          body: JSON.stringify([
            { "op": "replace", "path": "/status", "value": evaluationStatus }
          ]),
          credentials: "include",
          headers: { "Content-Type": "application/json-patch+json", "If-Match": `"${evaluation.version}"` },
          method: "PATCH",
        })
        .then(r => this.readSaveResponse(r));
      }
    })
    .catch(error => { this.reportSaveError(error); throw error; });
  }
}
