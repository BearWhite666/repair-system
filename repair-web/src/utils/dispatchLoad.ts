export type DispatchLoad = { load: number; maxLoad: number }

export function loadConfirmation(worker?: DispatchLoad): DispatchLoad | undefined {
  if (!worker || worker.load < worker.maxLoad) return
  return { load: worker.load, maxLoad: worker.maxLoad }
}

export function loadStatus({ load, maxLoad }: DispatchLoad) {
  if (load > maxLoad) return '超出 ' + (load - maxLoad) + ' 单'
  return load === maxLoad ? '已满载' : ''
}

export function loadColor({ load, maxLoad }: DispatchLoad) {
  return load > maxLoad ? 'text-danger-fg' : load === maxLoad ? 'text-warning-fg' : 'text-success-fg'
}

export function candidateLabel(worker: DispatchLoad & { name: string }) {
  return [worker.name, '在办 ' + worker.load + '/' + worker.maxLoad, loadStatus(worker)].filter(Boolean).join(' · ')
}

export function overloadWarning({ load, maxLoad }: DispatchLoad) {
  return `在办工单将从 ${load}/${maxLoad} 增至 ${load + 1}/${maxLoad}，超出自动派单上限 ${load + 1 - maxLoad} 单。`
}
