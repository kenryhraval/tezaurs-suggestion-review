import { useState } from 'react'
import type { SaveSense } from '../../api/types'
import { EditDialog } from '../shared/EditDialog'
import { SenseFields } from './SenseFields'
import { useQuery } from '@tanstack/react-query'
import { queries } from '../../api/queries'
import { errorMessage } from '../../api/request'
import * as sensesApi from '../../api/senses'
import { useReviewMutation } from '../../api/queryClient'

type Props = {
  reviewId: string
  onCreated: () => void
  onClose: () => void
}

export function CreateSenseDialog({ reviewId, onCreated, onClose }: Props) {
  const [gloss, setGloss] = useState('')
  const [parentSenseId, setParentSenseId] = useState('')
  const [inputError, setInputError] = useState('')

  const { data: senses = [] } = useQuery(queries.senses(reviewId))

  const create = useReviewMutation(reviewId, (sense: Omit<SaveSense, 'approved'>) =>
    sensesApi.createSense(reviewId, sense))

  function handleSave() {
    const definition = gloss.trim()
    if (!definition) {
      setInputError('Norādiet skaidrojumu.')
      return
    }
    setInputError('')
    create.mutate({ gloss: definition, parentSenseId: parentSenseId || null }, {
      onSuccess: () => {
        onCreated()
        onClose()
      },
    })
  }

  return <EditDialog title="Pievienot nozīmi" error={inputError || errorMessage(create.error)} busy={create.isPending} wide={false} onSubmit={handleSave} onCancel={onClose}>
    <SenseFields
      gloss={gloss}
      parentSenseId={parentSenseId}
      parentOptions={senses.filter((sense) => sense.parentSenseId === null)}
      busy={create.isPending}
      onGlossChange={setGloss}
      onParentChange={setParentSenseId}
    />
  </EditDialog>
}
