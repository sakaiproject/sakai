import { SakaiRubric } from "./SakaiRubric.js";
import { html, nothing } from "lit";
import "../sakai-rubric-criteria-readonly.js";
import "../sakai-rubric-pdf.js";

export class SakaiRubricReadonly extends SakaiRubric {

  static properties = {
    isSuperUser: { attribute: "is-super-user", type: Boolean },
  };

  render() {

    return html`
      <div class="rubric-title">
        <div>
          <button class="btn btn-icon rubric-toggle"
              data-bs-toggle="collapse"
              data-bs-target="#rubric-collapse-shared-${this.rubric.id}"
              aria-controls="rubric-collapse-shared-${this.rubric.id}"
              aria-expanded="false"
              title="${this._i18n.toggle_details} ${this.rubric.title}">
            <span class="fa fa-chevron-right"></span>
          </button>
          <span class="rubric-name">${this.rubric.title}</span>

          ${this.rubric.locked ? html`
            ${this.rubric.weighted ? html`
              <span
                tabindex="0"
                role="tooltip"
                title="${this.tr("weighted_status")}"
                aria-label="${this.tr("weighted_status")}"
                class="fa fa-percent icon-spacer">
              </span>
            ` : nothing }
          ${this.isSuperUser ? html`
            <span
              tabindex="0"
              role="tooltip"
              title="${this.rubric.title} ${this.tr("is_locked")}"
              aria-label="${this.rubric.title} ${this.tr("is_locked")}"
              class="locked fa fa-lock icon-spacer">
            </span>
            ` : nothing}
          ` : nothing}

          ${this.rubric.draft ? html`
            <span
              tabindex="0"
              role="tooltip"
              title="${this.tr("draft_info")}"
              aria-label="${this.tr("draft_info")}"
              class="highlight bold icon-spacer"
            >
              ${this.tr("draft_label")}
            </span>`
          : nothing}
        </div>

        <div class="d-none d-sm-block rubric-site-title">${this.rubric.siteTitle}</div>
        <div class="d-none d-sm-block rubric-creator-name">${this.rubric.creatorDisplayName}</div>
        <div class="d-none d-sm-block rubric-last-modified-by">${this.rubric.lastModifiedByDisplayName || this.tr("unknown_user")}</div>
        <div class="d-none d-sm-block">${this.rubric.formattedModifiedDate}</div>

        <div class="actions">
        ${this.isSuperUser ? html`
          <div class="action-container">
            <button type="button"
                class="btn btn-sm"
                title="${this.tr("revoke", [ this.rubric.title ])}"
                aria-label="${this.tr("revoke", [ this.rubric.title ])}"
                @click=${this.revokeShareRubric}>
              <span class="fa fa-users" aria-hidden="true"></span>
            </button>
          </div>
        ` : nothing}
          <div class="action-container">
            <button type="button"
                class="btn btn-sm clone"
                title="${this.tr("copy_to_site", [ this.rubric.title ])}"
                aria-label="${this.tr("copy_to_site", [ this.rubric.title ])}"
                @click=${this.copyToSite}>
              <span class="fa fa-copy" aria-hidden="true"></span>
            </button>
          </div>
          ${this.enablePdfExport ? html`
            <div class="action-container">
              <sakai-rubric-pdf
                  site-id="${this.siteId}"
                  rubric-title="${this.rubric.title}"
                  rubric-id="${this.rubric.id}">
              </sakai-rubric-pdf>
            </div>
          ` : nothing}
        ${this.isSuperUser && !this.rubric.locked ? html`
          <div class="action-container">
            <button type="button"
                class="btn btn-sm delete-rubric-button"
                title="${this.tr("remove", [ this.rubric.title ])}"
                aria-label="${this.tr("remove", [ this.rubric.title ])}"
                @click=${this.deleteRubric}>
              <span class="fa fa-times" aria-hidden="true"></span>
            </button>
          </div>
          ` : nothing}
        </div>
      </div>

      <div class="collapse" id="rubric-collapse-shared-${this.rubric.id}">
        ${this._renderCriteria ? html`
        <div class="rubric-details style-scope sakai-rubric">
          <sakai-rubric-criteria-readonly .criteria="${this.rubric.criteria}" .weighted=${this.rubric.weighted}></sakai-rubric-criteria-readonly>
        </div>
        ` : nothing}
      </div>
    `;
  }

  copyToSite(e) {

    e.stopPropagation();
    this.dispatchEvent(new CustomEvent("copy-to-site", { detail: this.rubric.id }));
  }

  deleteRubric(e) {

    e.stopPropagation();
    this.dispatchEvent(new CustomEvent("delete-rubric", { detail: { id: this.rubric.id, title: this.rubric.title, version: this.rubric.version }, bubbles: true, composed: true, }));
  }

  revokeShareRubric(e) {

    e.stopPropagation();
    this.dispatchEvent(new CustomEvent("revoke-shared-rubric", { detail: { id: this.rubric.id, title: this.rubric.title, shared: this.rubric.shared, ownerId: this.rubric.ownerId, version: this.rubric.version }, bubbles: true, composed: true, }));
  }
}
