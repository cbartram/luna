/**
 * Finds items whose names have every word of a search. Those that start with it come first, and otherwise the order stays.
 *
 * @author cbartram
 */
export function search(items, text) {
  const wanted = text.trim().toLowerCase();
  const words = wanted.split(/\s+/);
  const found = items.filter(({name}) => words.every(word => name.toLowerCase().includes(word)));
  const starts = ({name}) => name.toLowerCase().startsWith(wanted);
  return [...found.filter(starts), ...found.filter(item => !starts(item))];
}
