import { strFromU8, unzipSync } from 'fflate'

// A small file can unpack to a huge one.
const MAX_UNPACKED_BYTES = 20_000_000

/**
 * The text of a Word file, one paragraph to a line, starting with any page header, as CVs often keep the
 * name and contact details there. Throws if it isn't a Word file.
 */
export function readDocx(bytes) {
  let unpacked = 0
  const files = unzipSync(bytes, {
    filter: ({ name, originalSize }) => {
      if (!/\.(xml|rels)$/i.test(name)) {
        return false
      }
      unpacked += originalSize
      if (unpacked > MAX_UNPACKED_BYTES) {
        throw new Error('Too big')
      }
      return true
    },
  })
  const xml = (path) => parse(strFromU8(files[path]))

  // The main part isn't always called word/document.xml.
  const main = links(xml('_rels/.rels'), '').find(({ type }) => type === 'officeDocument').path
  const [folder, name] = main.split(/\/(?=[^/]*$)/)
  const body = xml(main)

  const relationships = files[`${folder}/_rels/${name}.rels`] ? links(xml(`${folder}/_rels/${name}.rels`), folder) : []
  const headerIds = [...body.getElementsByTagNameNS('*', 'headerReference')].map((reference) =>
    [...reference.attributes].find((attribute) => attribute.localName === 'id')?.value,
  )
  const headers = relationships
    .filter(({ type, id, path }) => type === 'header' && headerIds.includes(id) && files[path])
    .map(({ path }) => text(xml(path)))

  // Word keeps separate headers for the first and the even pages, which often say the same.
  return [...new Set(headers), text(body)]
    .join('\n')
    .replace(/[^\S\n]+\n/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
}

function parse(source) {
  const document = new DOMParser().parseFromString(source, 'application/xml')
  if (document.getElementsByTagName('parsererror').length > 0) {
    throw new Error('Not XML')
  }
  return document
}

function links(relationships, folder) {
  return [...relationships.getElementsByTagNameNS('*', 'Relationship')].map((link) => {
    const target = link.getAttribute('Target')
    return {
      id: link.getAttribute('Id'),
      type: link.getAttribute('Type').split('/').pop(),
      path: target.startsWith('/') ? target.slice(1) : [folder, target].filter(Boolean).join('/'),
    }
  })
}

// Names are compared without their namespace, because Word has two sets of namespaces.
function text(node) {
  switch (node.localName) {
    case 't':
      return node.textContent
    case 'tab':
      return '\t'
    case 'br':
    case 'cr':
      return '\n'
    case 'noBreakHyphen':
      return '-'
    // Settings, which include tab stops, and text that a tracked change moved away.
    case 'pPr':
    case 'moveFrom':
      return ''
    // The same content twice, for newer and older versions of Word.
    case 'AlternateContent':
      return node.firstElementChild ? text(node.firstElementChild) : ''
    case 'p':
      return `${childText(node)}\n`
    // A text box sits in the middle of a paragraph.
    case 'txbxContent':
      return `\n${childText(node)}`
    default:
      return childText(node)
  }
}

function childText(node) {
  return [...node.children].map(text).join('')
}
