import type { ComponentProps } from 'react'
import './ui.css'

export default function Input({ className, ...props }: ComponentProps<'input'>) {
  return <input className={`ui-input ${className ?? ''}`} {...props} />
}
