import { SakaiShadowElement } from "@sakai-ui/sakai-element";
import { html, css } from "lit";
import "@sakai-ui/sakai-icon/sakai-icon.js";
import "@sakai-ui/sakai-button/sakai-button.js";
import { loadProperties as lp } from "@sakai-ui/sakai-i18n";

export class SakaiDialogContent extends SakaiShadowElement {

  static properties = { _baseI18n: { state: true } };

  constructor() {

    super();

    lp("dialog-content").then(r => this._baseI18n = r);
  }

  close() {
    this.dispatchEvent(new Event("close-overlay", { bubbles: true }));
  }

  cancel() {
    this.close();
  }

  loadProperties(options) {
    return lp(options);
  }

  title() {}

  content() {}

  buttons() {}

  shouldUpdate() {
    return this._baseI18n;
  }

  render() {

    return html`
      <div id="container">
        <div id="titlebar">
          <div id="title">${this.title()}</div>
          <div id="close">
            <a href="javascript:;"
                @click=${this.close}
                aria-label="${this._baseI18n.close}"
                title="${this._baseI18n.close}">
              <sakai-icon type="close"></sakai-icon>
            </a>
          </div>
        </div>
        <div id="content">
          ${this.content()}
        </div>
        <div id="buttonbar">
          ${this.buttons()}
          <sakai-button @click=${this.cancel}>${this._baseI18n.cancel}</sakai-button>
        </div>
      </div>
    `;
  }

  static styles = css`
    a {
      color: var(--link-color);
    }
    a:hover { 
      color: var(--link-hover-color);
    }
    a:active {
      color: var(--link-active-color);
    }
    a:visited {
      color: var(--link-visited-color);
    }
      #container {
        background-color: var(--sakai-background-color-1, #fff);
        color: var(--sakai-text-color-1, inherit);
        font-family: var(--sakai-font-family);
        min-width: 300px;
        border: 1px solid var(--sakai-border-color, #ddd);
        border-radius: var(--bs-border-radius, 0.375rem);
        box-shadow: var(--elevation-8dp, 0 0.5rem 1.25rem rgba(0, 0, 0, 0.12));
        overflow: hidden;
      }
        #titlebar {
          padding: 14px;
          display: flex;
          font-size: 16px;
          align-items: center;
          background-color: var(--sakai-background-color-2, var(--sakai-background-color-3));
          border-bottom: var(--sakai-border-color, #ddd) solid 1px;
        }
          #title {
            flex: 2;
            font-weight: 600; 
            color: var(--sakai-text-color-1, inherit);
          }
          #close {
            flex: 1;
            text-align: right;
          }
        #content {
          background-color: var(--sakai-background-color-1, var(--sakai-modal-content-bg, #fff));
          color: var(--sakai-text-color-1, inherit);
          padding: 1.25rem;
          text-align: justify;
        }

        #content input:not([type="checkbox"]):not([type="radio"]),
        #content textarea,
        #content select {
          background-color: var(--sakai-background-color-1, #1e1e1e);
          color: var(--sakai-text-color-1, #eee);
          border: 1px solid var(--sakai-border-color, #444);
          border-radius: var(--bs-border-radius, 0.25rem);
          font-family: var(--sakai-font-family, inherit);
          color-scheme: dark;
        }

        #content input:not([type="checkbox"]):not([type="radio"]):focus,
        #content textarea:focus,
        #content select:focus {
          outline: 2px solid var(--sakai-focus-color, var(--link-color, #4da3ff));
          outline-offset: 1px;
        }
          div.label {
            margin-bottom: 4px;
            color: var(--sakai-text-color-1, inherit); 
            font-weight: 600;
          }
          div.input {
            margin-bottom: 10px;
          }

      #buttonbar {
        background-color: var(--sakai-background-color-1, var(--sakai-modal-content-bg, #fff));
        border-top: 1px solid var(--sakai-border-color, #ddd);
        display: flex;
        justify-content: flex-end;
        padding: 0.75rem 1.25rem; gap: 0.5rem;
      }

        sakai-button {
          margin-left: 10px;
        }
  `;
}
