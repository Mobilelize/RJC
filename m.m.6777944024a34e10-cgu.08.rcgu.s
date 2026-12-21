	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.08"
	.def	_ZN4core4hash11BuildHasher8hash_one17hc183dc5d15da1cfeE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core4hash11BuildHasher8hash_one17hc183dc5d15da1cfeE,unique,0
	.globl	_ZN4core4hash11BuildHasher8hash_one17hc183dc5d15da1cfeE
	.p2align	4
_ZN4core4hash11BuildHasher8hash_one17hc183dc5d15da1cfeE:
	mov	r8, qword ptr [rcx]
	mov	r9, qword ptr [rcx + 8]
	movabs	r10, 8317987319222330741
	xor	r10, r8
	movabs	r11, 7237128888997146477
	xor	r11, r9
	movabs	rax, 7816392313619706465
	xor	rax, r8
	movzx	edx, dl
	movabs	rcx, 72057594037927936
	or	rcx, rdx
	movabs	r8, 8459277849192588659
	xor	r8, rdx
	xor	r8, r9
	add	r10, r11
	add	rax, r8
	rorx	rdx, r11, 51
	xor	rdx, r10
	rorx	r8, r8, 48
	xor	r8, rax
	rorx	r9, r10, 32
	add	rax, rdx
	add	r9, r8
	rorx	rdx, rdx, 47
	xor	rdx, rax
	rorx	r8, r8, 43
	xor	r8, r9
	rorx	rax, rax, 32
	xor	r9, rcx
	xor	rax, 255
	add	r9, rdx
	add	rax, r8
	rorx	rcx, rdx, 51
	xor	rcx, r9
	rorx	rdx, r8, 48
	xor	rdx, rax
	rorx	r8, r9, 32
	add	rax, rcx
	add	r8, rdx
	rorx	rcx, rcx, 47
	xor	rcx, rax
	rorx	rdx, rdx, 43
	xor	rdx, r8
	rorx	rax, rax, 32
	add	r8, rcx
	add	rax, rdx
	rorx	rcx, rcx, 51
	xor	rcx, r8
	rorx	rdx, rdx, 48
	xor	rdx, rax
	rorx	r8, r8, 32
	add	rax, rcx
	add	r8, rdx
	rorx	rcx, rcx, 47
	xor	rcx, rax
	rorx	rdx, rdx, 43
	xor	rdx, r8
	rorx	r9, rax, 32
	add	r8, rcx
	add	r9, rdx
	rorx	rax, rcx, 51
	xor	rax, r8
	rorx	rcx, rdx, 48
	xor	rcx, r9
	add	r9, rax
	rorx	rax, rax, 47
	rorx	rcx, rcx, 43
	xor	rcx, rax
	rorx	rax, r9, 32
	xor	rax, r9
	xor	rax, rcx
	ret

