import { Field, conditions, statuses } from '@/lib/ui';
import { categoryName } from '../settings/register';

export const acquisitionMethods = ['PURCHASED', 'GIFT', 'INHERITED', 'BUILT', 'LEASED', 'RENTED', 'OTHER'];
export const ownershipStatuses = ['OWNED', 'FINANCED', 'LEASED', 'RENTED', 'BORROWED'];

export function assetFields(categories: any[] = [], a: any = {}, own: any[] = []): Field[] {
  return [
    { name: 'name', required: true, value: a.name },
    { name: 'categoryId', label: 'Category', type: 'select', value: a.categoryId, options: categories.map(c => [c.id, categoryName(categories, c.id)]) },
    { name: 'assetType', label: 'Asset type', value: a.assetType },
    { name: 'brand', value: a.brand },
    { name: 'manufacturer', value: a.manufacturer },
    { name: 'model', value: a.model },
    { name: 'serialNumber', value: a.serialNumber },
    { name: 'barcode', value: a.barcode },
    { name: 'externalProductId', label: 'External product ID', value: a.externalProductId },
    { name: 'sku', label: 'SKU', value: a.sku },
    { name: 'status', type: 'select', value: a.status, options: statuses },
    ...(own.length ? [{ name: 'statusLabel', label: 'Your own status', type: 'select' as const, value: a.statusLabel, options: own.map(s => [s.name, s.name] as [string, string]), hint: 'Replaces the status above' }] : []),
    { name: 'condition', type: 'select', value: a.condition, options: conditions },
    { name: 'conditionLabel', label: 'Condition in your words', value: a.conditionLabel },
    { name: 'acquisitionMethod', label: 'How it was acquired', type: 'select', value: a.acquisitionMethod, options: acquisitionMethods },
    { name: 'ownershipStatus', label: 'Ownership', type: 'select', value: a.ownershipStatus, options: ownershipStatuses },
    { name: 'tags', hint: 'Separate with commas', value: a.tags?.join(', ') },
    { name: 'customFields', label: 'Your own fields', type: 'textarea', hint: 'One on each line, as Name: value', value: Object.entries(a.customFields ?? {}).map(([k, v]) => `${k}: ${v}`).join('\n') },
    { name: 'description', label: 'Notes', type: 'textarea', value: a.description },
  ];
}

export function assetBody(v: Record<string, any>) {
  const custom = String(v.customFields ?? '').split('\n').map(line => {
    const at = line.indexOf(':');
    return at < 1 ? null : [line.slice(0, at).trim(), line.slice(at + 1).trim()];
  }).filter((pair): pair is string[] => !!pair && !!pair[0]);
  return {
    ...v,
    tags: v.tags ? String(v.tags).split(',').map(t => t.trim()).filter(Boolean) : [],
    customFields: Object.fromEntries(custom),
  };
}
