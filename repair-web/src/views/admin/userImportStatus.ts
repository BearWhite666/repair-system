import type { Job } from '@/api/users'

export const importStatuses: Record<Job['status'], string> = {
  QUEUED: '排队中',
  RUNNING: '导入中',
  COMPLETE: '处理完成',
  INTERRUPTED: '处理已中断',
}

export function isTerminalImport(job: Job) {
  return job.status === 'COMPLETE' || job.status === 'INTERRUPTED'
}
