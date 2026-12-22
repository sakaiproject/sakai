import { expect, waitUntil } from "@open-wc/testing";

export async function checkImagePan(editor) {

  await waitUntil(() => editor.cropper?.getCanvasData().width, "Cropper did not load the image");

  const click = icon => editor.renderRoot.querySelector(`sakai-icon[type="${icon}"]`).click();
  const position = () => editor.cropper.getCanvasData();

  click("add");
  const start = position();
  click("up");
  const up = position().top;
  expect(up).to.be.lessThan(start.top);
  click("down");
  expect(position().top).to.be.greaterThan(up);
  click("left");
  const left = position().left;
  expect(left).to.be.lessThan(start.left);
  click("right");
  expect(position().left).to.be.greaterThan(left);
}
