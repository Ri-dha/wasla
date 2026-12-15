/**
 * Axis labels share one row: with long labels (Arabic month names) only every second or third
 * one fits a phone-wide chart. Counted back from the last label, so the newest is always named.
 */
export function shownLabels(labels: string[]): boolean[] {
  const longest = Math.max(1, ...labels.map((label) => label.length));
  const every = Math.max(1, Math.ceil((labels.length * longest * 6.5) / 290));
  return labels.map((_, i) => (labels.length - 1 - i) % every === 0);
}
