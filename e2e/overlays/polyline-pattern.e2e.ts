import { readFile } from 'node:fs/promises';
import { expect } from 'e2e';
import { PNG } from 'pngjs';
import { test } from '../fixtures';

const regionMargin = 0.25;
const regionEnd = 1 - regionMargin;
const highChannel = 200;
const minimumSegmentPixels = 4;

function readStroke(image: PNG) {
  const left = Math.ceil(image.width * regionMargin);
  const right = Math.floor(image.width * regionEnd);
  const minimumSolidPixels = (right - left) * 0.8;
  let hasDashes = false;
  for (
    let y = Math.ceil(image.height * regionMargin);
    y < image.height * regionEnd;
    y++
  ) {
    let runs = 0;
    let runLength = 0;
    let gapLength = 0;
    for (let x = left; x < right; x++) {
      const offset = (y * image.width + x) * 4;
      const isStroke =
        image.data[offset] > highChannel &&
        image.data[offset + 1] < 80 &&
        image.data[offset + 2] > highChannel;
      if (isStroke) {
        gapLength = 0;
        runLength++;
        if (runLength >= minimumSolidPixels) return 'solid';
        if (runLength === minimumSegmentPixels) runs++;
      } else {
        gapLength++;
        if (gapLength >= minimumSegmentPixels) runLength = 0;
      }
    }
    if (runs >= 3) hasDashes = true;
  }
  return hasDashes ? 'dashed' : 'unknown';
}

test(
  'renders a dashed polyline and restores a solid line when the pattern is removed',
  { timeout: 240_000 },
  async ({ app, screen }) => {
    await app.open();
    await expect(screen.getByText('Naver Map Examples')).toBeVisible({
      timeout: 120_000,
    });
    const menuItem = screen.getByTestId('example-menu-polyline');
    await screen.scrollUntilVisible(menuItem);
    await menuItem.tap();

    const stroke = (name: string) =>
      expect.poll(
        async () => {
          const screenshot = await app.screenshot(name);
          return readStroke(PNG.sync.read(await readFile(screenshot)));
        },
        { interval: 500 }
      );

    await stroke('polyline-solid').toBe('solid');
    await screen.getByRole('button', 'Apply dash pattern').tap();
    await stroke('polyline-dashed').toBe('dashed');
    await screen.getByRole('button', 'Clear dash pattern').tap();
    await stroke('polyline-cleared').toBe('solid');
  }
);
