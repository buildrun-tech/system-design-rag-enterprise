import './ui/ui.css'

export default function PageSkeleton() {
  return (
    <div className="page-skeleton" role="status" aria-label="Carregando">
      <span className="skeleton" />
      <span className="skeleton skeleton--card" />
    </div>
  )
}
