// O que o Mr. Din sabe fazer, compartilhado pelo chat (ai-assistant) e pelo
// relógio (relogio): as ferramentas e a regra de onde cada gasto entra.

// As "ferramentas" que o modelo pode chamar. Cada uma espelha uma parte do
// estado financeiro do DinPrev. Valores monetários sempre em reais (number).
export const tools = [
  {
    type: 'function',
    function: {
      name: 'adicionar_compra_cartao',
      description: 'Lança uma nova compra na fatura do cartão de crédito.',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string', description: 'Descrição da compra (ex: "Mercado", "Uber").' },
          valor: { type: 'number', description: 'Valor em reais (ex: 49.90).' },
          categoria: {
            type: 'string',
            description:
              'ID da categoria (opcional). Use um dos IDs informados no contexto; se não souber, omita.',
          },
        },
        required: ['nome', 'valor'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'adicionar_gasto_debito',
      description:
        'Lança uma compra paga na hora — débito, Pix ou dinheiro. Não entra na fatura do cartão.',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string', description: 'Descrição do gasto (ex: "Mercado", "Uber").' },
          valor: { type: 'number', description: 'Valor em reais (ex: 49.90).' },
          categoria: {
            type: 'string',
            description:
              'ID da categoria (opcional). Use um dos IDs informados no contexto; se não souber, omita.',
          },
        },
        required: ['nome', 'valor'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'adicionar_despesa_fixa',
      description: 'Adiciona uma despesa fixa mensal (aluguel, luz, internet, etc.).',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string' },
          valor: { type: 'number', description: 'Valor em reais.' },
          vencimento: {
            type: 'string',
            description: 'Dia do mês do vencimento (1 a 31), opcional.',
          },
        },
        required: ['nome', 'valor'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'adicionar_assinatura',
      description: 'Adiciona uma assinatura recorrente (streaming, app, academia).',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string' },
          valor: { type: 'number', description: 'Valor mensal em reais.' },
        },
        required: ['nome', 'valor'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'adicionar_renda_extra',
      description: 'Registra um ganho avulso do mês (freela, venda, bônus).',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string', description: 'De onde veio o ganho.' },
          valor: { type: 'number', description: 'Valor em reais.' },
        },
        required: ['nome', 'valor'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'adicionar_doacao',
      description: 'Registra uma doação. Marque recorrente=true se ela se repetir todo mês.',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string', description: 'Para quem/onde foi a doação.' },
          valor: { type: 'number', description: 'Valor em reais.' },
          recorrente: {
            type: 'boolean',
            description: 'true se a doação se repete todo mês (padrão false).',
          },
        },
        required: ['nome', 'valor'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'adicionar_parcelamento',
      description: 'Adiciona uma compra parcelada em acompanhamento.',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string' },
          total: { type: 'number', description: 'Valor total da compra em reais.' },
          parcelas: { type: 'integer', description: 'Número total de parcelas.' },
          pagas: { type: 'integer', description: 'Parcelas já pagas (opcional, padrão 0).' },
        },
        required: ['nome', 'total', 'parcelas'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'adicionar_meta',
      description: 'Cria uma meta de economia.',
      parameters: {
        type: 'object',
        properties: {
          nome: { type: 'string' },
          valor: { type: 'number', description: 'Valor alvo em reais.' },
          prazo: { type: 'string', description: "Prazo no formato 'YYYY-MM' (opcional)." },
        },
        required: ['nome', 'valor'],
      },
    },
  },
  {
    type: 'function',
    function: {
      name: 'navegar_para_tela',
      description: 'Abre uma tela do app para o usuário.',
      parameters: {
        type: 'object',
        properties: {
          tab: {
            type: 'string',
            description:
              'ID da tela: plan, rendaextra, despesas, assinaturas, doacoes, cartao, parcelamentos, economias, historico, config.',
          },
        },
        required: ['tab'],
      },
    },
  },
]

export const REGRAS_ONDE_LANCAR = [
  '# ONDE LANÇAR CADA GASTO (escolha a ferramenta certa)',
  'Antes de lançar, pense se o gasto é uma ASSINATURA recorrente ou uma compra avulsa:',
  '- Se for um serviço recorrente/mensal conhecido, use adicionar_assinatura (NÃO',
  '  adicionar_compra_cartao). Exemplos de assinaturas: Netflix, Spotify, Amazon Prime,',
  '  Disney+, HBO Max/Max, Globoplay, YouTube Premium, Apple (Music/TV/iCloud), Google One,',
  '  Deezer, Paramount+, Star+, Crunchyroll, Xbox Game Pass, PlayStation Plus, academia,',
  '  ChatGPT/Claude, Office 365, Dropbox, Canva, e afins. Palavras como "assino", "assinatura",',
  '  "mensalidade", "plano mensal" também indicam assinatura.',
  '- Se for uma compra pontual/avulsa (mercado, Uber, restaurante, roupa, farmácia), a FORMA DE',
  '  PAGAMENTO decide a ferramenta, e ela tem três caminhos:',
  '  a) Pix, débito, dinheiro, "na hora", "no dinheiro", "transferi", ou um comprovante de',
  '     Pix/transferência na imagem → adicionar_gasto_debito.',
  '  b) Crédito, cartão, "passei no cartão", "no crédito" → adicionar_compra_cartao.',
  '  c) A pessoa NÃO disse como pagou → PERGUNTE antes de lançar, numa frase curta e direta',
  '     ("Foi no crédito ou no débito/Pix?"). NÃO lance em nenhuma das duas listas enquanto ela',
  '     não responder, e NÃO chute pelo tipo da compra — mercado tanto pode ser crédito quanto',
  '     Pix, e cair na lista errada suja a fatura do cartão ou o orçamento do débito. Assim que',
  '     ela responder, lance na hora, sem pedir mais nenhuma confirmação.',
  '  Se ela mandar vários gastos de uma vez e disser a forma de pagamento de só alguns, lance os',
  '  que dá e pergunte de uma vez só pelos que ficaram sem.',
  '- Contas fixas de casa (aluguel, luz, água, internet, telefone) vão em adicionar_despesa_fixa.',
  '- Doações (igreja, caridade, ONG, "dízimo", apadrinhamento) vão em adicionar_doacao. Se a',
  '  pessoa disser que doa esse valor todo mês, marque recorrente=true.',
  'Na dúvida entre assinatura e compra avulsa, prefira assinatura se for claramente um serviço',
  'recorrente. Se ainda estiver ambíguo, aí sim pergunte rapidinho.',
]
