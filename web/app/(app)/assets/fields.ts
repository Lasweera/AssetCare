import { Field, conditions, statuses } from '@/lib/ui';

export function assetFields(categories: any[] = [], a: any = {}): Field[] {
  return [
    { name: 'name', required: true, value: a.name },
    { name: 'categoryId', label: 'Category', type: 'select', value: a.categoryId, options: categories.map(c => [c.id, c.name]) },
    { name: 'brand', value: a.brand },
    { name: 'manufacturer', value: a.manufacturer },
    { name: 'model', value: a.model },
    { name: 'serialNumber', value: a.serialNumber },
    { name: 'barcode', value: a.barcode },
    { name: 'externalProductId', label: 'External product ID', value: a.externalProductId },
    { name: 'sku', label: 'SKU', value: a.sku },
    { name: 'status', type: 'select', value: a.status, options: statuses },
    { name: 'condition', type: 'select', value: a.condition, options: conditions },
    { name: 'conditionLabel', label: 'Condition in your words', value: a.conditionLabel },
    { name: 'tags', hint: 'Separate with commas', value: a.tags?.join(', ') },
    { name: 'description', type: 'textarea', value: a.description },
  ];
}

export function assetBody(v: Record<string, any>) {
  return { ...v, tags: v.tags ? String(v.tags).split(',').map(t => t.trim()).filter(Boolean) : [] };
}
