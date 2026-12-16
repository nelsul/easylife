package httpapi

import (
	"errors"
	"net/http"
	"strings"

	"github.com/nelsul/easylife/api/internal/domain"
)

// The messages people read, in Portuguese (the default) and English, chosen by Accept-Language.
type message struct {
	status int
	pt, en string
}

var messages = map[string]message{
	domain.ErrUnauthenticated.Code:     {401, "Entre para continuar.", "Sign in to continue."},
	domain.ErrAccountsUnavailable.Code: {503, "Não deu para conferir o seu login agora. Tente de novo.", "We couldn't check your sign-in right now. Try again."},
	domain.ErrNotFound.Code:            {404, "Não encontrado.", "Not found."},
	domain.ErrOwnerOnly.Code:           {403, "Só o dono da casa pode fazer isso.", "Only the house's owner can do that."},
	domain.ErrOwnerCannotLeave.Code:    {409, "O dono não pode sair da própria casa. Para encerrá-la, apague a casa.", "The owner can't leave their own house. To close it, delete the house."},
	domain.ErrHouseName.Code:           {400, "Dê um nome à casa, com até 60 letras.", "Give the house a name of up to 60 characters."},
	domain.ErrNotFriends.Code:          {403, "Você só pode convidar amigos.", "You can only invite friends."},
	domain.ErrAlreadyMember.Code:       {409, "Essa pessoa já está na casa.", "They're already in this house."},
	domain.ErrLinkExpired.Code:         {410, "Esse link não vale mais. Peça um novo ao dono da casa.", "This link no longer works. Ask the house's owner for a new one."},
	domain.ErrItemName.Code:            {400, "Dê um nome ao item, com até 80 letras.", "Give the item a name of up to 80 characters."},
	domain.ErrBadItem.Code:             {400, "Algum campo do item não está certo. Confira e tente de novo.", "Something in the item isn't right. Check it and try again."},
	domain.ErrLocationName.Code:        {400, "Dê um nome ao local, com até 40 letras.", "Give the place a name of up to 40 characters."},
	domain.ErrBuiltInLocation.Code:     {409, "Geladeira, freezer e despensa não podem ser renomeados nem apagados.", "The fridge, freezer and pantry can't be renamed or deleted."},
	domain.ErrExpiringDays.Code:        {400, "Escolha de 0 a 30 dias.", "Choose 0 to 30 days."},
	domain.ErrBadPhoto.Code:            {400, "A foto precisa ser um JPEG de até 1 MB.", "The photo must be a JPEG of up to 1 MB."},
	domain.ErrNotAReceipt.Code:         {422, "Não encontrei uma nota fiscal aqui. Tente uma foto mais nítida, com a nota inteira.", "That doesn't look like a receipt. Try a sharper photo of the whole receipt."},
	domain.ErrReceiptAdded.Code:        {409, "Essa nota já foi adicionada a esta casa.", "This receipt is already in this house."},
	domain.ErrNFCeState.Code:           {400, "Ainda não lemos o QR de notas desse estado. Use a foto da nota.", "We can't read QR codes from this state yet. Use a photo of the receipt."},
	domain.ErrNFCeUnavailable.Code:     {502, "O site da SEFAZ não respondeu. Tente de novo daqui a pouco, ou use a foto da nota.", "The SEFAZ site didn't answer. Try again soon, or use a photo of the receipt."},
	domain.ErrAIUnavailable.Code:       {503, "Não deu para ler a nota agora. Tente de novo daqui a pouco.", "We couldn't read the receipt right now. Try again soon."},
	domain.ErrBadReceiptPhoto.Code:     {400, "A foto da nota precisa ser um JPEG de até 4 MB.", "The receipt photo must be a JPEG of up to 4 MB."},
	domain.ErrNothingSeen.Code:         {422, "Não encontrei itens nessa foto. Tente uma foto mais de perto, com boa luz.", "No items found in that photo. Try a closer photo, in good light."},
	domain.ErrBadDevice.Code:           {400, "Aparelho inválido.", "Invalid device."},
	domain.ErrRecipeTitle.Code:         {400, "Dê um título à receita, com até 80 letras.", "Give the recipe a title of up to 80 characters."},
	domain.ErrBadRecipe.Code:           {400, "A receita precisa de pelo menos um ingrediente e um passo. Confira os campos.", "A recipe needs at least one ingredient and one step. Check the fields."},
	domain.ErrRecipePhotos.Code:        {409, "Uma receita pode ter até 10 fotos.", "A recipe can have up to 10 photos."},
	domain.ErrAuthorOnly.Code:          {403, "Só quem escreveu a receita pode fazer isso.", "Only the recipe's author can do that."},
	domain.ErrAdminOnly.Code:           {403, "Só os admins de receitas podem fazer isso.", "Only recipe admins can do that."},
	domain.ErrRecipeAI.Code:            {503, "Não deu para criar a receita agora. Tente de novo daqui a pouco.", "We couldn't make the recipe right now. Try again soon."},
	domain.ErrCaption.Code:             {400, "A legenda pode ter até 150 letras.", "A caption can have up to 150 characters."},
	domain.ErrBadAudience.Code:         {400, "Escolha quem vê: todos os amigos, todos menos alguns, ou só alguns.", "Choose who sees it: all friends, all but some, or only some."},
	domain.ErrNoAudience.Code:          {422, "Ninguém veria esse status. Escolha pelo menos um amigo.", "Nobody would see this status. Choose at least one friend."},
	domain.ErrBadReaction.Code:         {400, "Essa reação não existe.", "That reaction doesn't exist."},
	domain.ErrReply.Code:               {400, "Escreva uma resposta de até 300 letras.", "Write a reply of up to 300 characters."},
	domain.ErrOwnStatus.Code:           {409, "Esse status é seu.", "That status is yours."},
	domain.ErrEmptyStock.Code:          {422, "O estoque está vazio. Adicione o que tem em casa para a IA criar uma receita.", "The stock is empty. Add what's at home so the AI can make a recipe."},
	"bad_request":                      {400, "Pedido inválido.", "Invalid request."},
	"server":                           {500, "Algo deu errado do nosso lado. Tente de novo.", "Something went wrong on our side. Try again."},
}

// english tells whether the request prefers English over Portuguese.
func english(r *http.Request) bool {
	for _, part := range strings.Split(r.Header.Get("Accept-Language"), ",") {
		tag := strings.ToLower(strings.TrimSpace(strings.SplitN(part, ";", 2)[0]))
		switch {
		case strings.HasPrefix(tag, "pt"):
			return false
		case strings.HasPrefix(tag, "en"):
			return true
		}
	}
	return false
}

// writeError answers with the message for code, or for err when it is a domain.Error.
func (s *Server) writeError(w http.ResponseWriter, r *http.Request, err error) {
	code := "server"
	var de *domain.Error
	if errors.As(err, &de) {
		code = de.Code
	}
	m, ok := messages[code]
	if !ok {
		code, m = "server", messages["server"]
	}
	if m.status >= 500 {
		s.Log.Error("request failed", "method", r.Method, "path", r.URL.Path, "err", err)
	}
	text := m.pt
	if english(r) {
		text = m.en
	}
	writeJSON(w, m.status, map[string]string{"error": text, "code": code})
}
