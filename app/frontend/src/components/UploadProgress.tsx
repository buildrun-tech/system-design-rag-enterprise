export interface Upload {
  name: string
  percent: number
}

// Com 100% dos bytes enviados o servidor ainda está guardando o arquivo: a barra passa a indeterminada
export default function UploadProgress({ name, percent }: Upload) {
  const sending = percent < 100
  return (
    <div className="upload-progress">
      <span className="truncate" title={name}>
        {name}
      </span>
      <div
        className={`progress${sending ? '' : ' progress--indeterminate'}`}
        role="progressbar"
        aria-label={`Envio de ${name}`}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={sending ? percent : undefined}
      >
        <div className="progress__bar" style={sending ? { width: `${percent}%` } : undefined} />
      </div>
      <small className="text-muted">{sending ? `Enviando… ${percent}%` : 'Finalizando o envio…'}</small>
    </div>
  )
}
